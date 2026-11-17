package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.launch.ConnectionOpenIntent;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.McpAccessPreset;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JMenuItem;
import javax.swing.JComboBox;
import javax.swing.JPopupMenu;
import javax.swing.JTextField;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.event.ActionEvent;
import java.awt.event.MouseEvent;
import java.nio.file.Path;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class ConnectionTreeActionAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @CsvSource({"false,true", "false,false", "true,true"})
    void shouldCopyTheReviewedVirtualProfileIntoTheChosenLocalGroup(boolean fileInventory, boolean confirm) throws Exception {
        var mapper = new SettingsJsonMapper();
        var profileFolder = Files.createDirectories(home.resolve(".audatty"));
        String sourceId = fileInventory ? "file-inventory" : "ssh-config";
        String profileId = fileInventory ? "origin" : "ssh-config:origin";
        Path sourceFile = fileInventory ? home.resolve("inventory.json")
                : Files.createDirectories(home.resolve(".ssh")).resolve("config");
        String source = fileInventory ? """
                {"schemaVersion":1,"profiles":[{"id":"origin","name":"Inventory Origin","host":"origin.example.test",
                  "port":2222,"account":"operator"}]}
                """ : """
                Host origin
                    HostName origin.example.test
                    Port 2222
                    User operator
                """;
        Files.writeString(sourceFile, source);
        String declaration = fileInventory ? """
                {"id":"file-inventory","name":"Inventory","type":"FILE_INVENTORY","enabled":true,"location":%s}
                """.formatted(mapper.objectMapper().writeValueAsString(sourceFile.toString())) : """
                {"id":"ssh-config","name":"OpenSSH","type":"SSH_CONFIG","enabled":true}
                """;
        Path settingsFile = Files.writeString(profileFolder.resolve("settings.json"), """
                {"applicationName":"Audatty copy fixture","lastPort":22,"configurationTree":{"version":2,"sources":[
                  {"id":"internal","name":"Audatty","type":"INTERNAL","enabled":true,
                   "rootGroup":{"id":"root","name":"Connections","groups":[{"id":"ops","name":"Ops"}]}},%s],
                  "virtualServerOverlays":[{"sourceId":"ssh-config","serverKey":"origin","mcpAccessPreset":"READ_ONLY",
                    "terminalPreferences":{"fontSize":17}}]}}
                """.formatted(declaration));
        new ApplicationSettingsStore(settingsFile, mapper).load();
        try (var app = new GuiWorkspaceFixture(home, (p, size, listener) -> {
            throw new AssertionError("Copying a profile must not connect");
        })) {
            await(() -> treeProfile(app, sourceId, profileId).isPresent());
            LocalEnvironmentSettings.write(ConnectionNodeKey.server(sourceId, profileId).externalForm(),
                    ExecutionContext.Environment.PRODUCTION);
            app.select(edt(() -> treeProfile(app, sourceId, profileId).orElseThrow()));
            app.clickLater("Copy to Local Profile…");
            var dialog = app.dialog("Copy to Local Profile");
            edt(() -> {
                var destination = children(dialog).filter(JComboBox.class::isInstance).map(JComboBox.class::cast)
                        .findFirst().orElseThrow();
                assertThat(destination.getItemAt(1).toString()).endsWith("Ops");
                destination.setSelectedIndex(1);
                var name = children(dialog).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                        .filter(JTextField::isEditable).findFirst().orElseThrow();
                name.setText("Local origin");
            });
            app.answer(dialog, confirm ? "Copy Profile" : "Cancel");
            await(() -> !dialog.isShowing());
            var store = new ApplicationSettingsStore(app.settingsFile, mapper);
            if (confirm) {
                await(() -> ((DefaultMutableTreeNode) app.factory.connectionTree.getLastSelectedPathComponent())
                        .getUserObject() instanceof ServerNode selected && selected.persisted());
                var copied = store.load().rootGroup().groups().getFirst().servers().getFirst();
                assertThat(copied.id()).isNotEqualTo(profileId);
                assertThat(copied.name()).isEqualTo("Local origin");
                assertThat(copied.host()).isEqualTo("origin.example.test");
                assertThat(copied.port()).isEqualTo(2222);
                assertThat(copied.username()).isEqualTo("operator");
                assertThat(copied.mcpAccessPreset()).isEqualTo(McpAccessPreset.OFF);
                if (!fileInventory) assertThat(copied.terminalPreferences().fontSize()).isEqualTo(17);
                assertThat(LocalEnvironmentSettings.read(ConnectionNodeKey.server("internal", copied.id()).externalForm()))
                        .isEqualTo(ExecutionContext.Environment.PRODUCTION);
            } else {
                assertThat(store.load().rootGroup().groups().getFirst().servers()).isEmpty();
            }
            assertThat(edt(() -> treeProfile(app, sourceId, profileId).orElseThrow().persisted())).isFalse();
            assertThat(Files.readString(sourceFile)).isEqualTo(source);
        }
    }

    private static Optional<ServerNode> treeProfile(GuiWorkspaceFixture app, String source, String id) {
        var root = (DefaultMutableTreeNode) app.factory.connectionTree.getModel().getRoot();
        return Collections.list(root.depthFirstEnumeration()).stream().map(DefaultMutableTreeNode.class::cast)
                .map(DefaultMutableTreeNode::getUserObject).filter(ServerNode.class::isInstance).map(ServerNode.class::cast)
                .filter(server -> source.equals(server.sourceId()) && id.equals(server.profile().id())).findFirst();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Enter", "Double click", "Profile button", "Connections menu", "Row popup", "External review"})
    void shouldConnectToTheExactProfileFromEveryLaunchSurface(String surface) throws Exception {
        var connected = new ConcurrentLinkedQueue<String>();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            connected.add(parameters.host());
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) {}
                @Override public void resize(TerminalSize size) {}
                @Override public void close() {}
            };
        })) {
            app.select(edt(() -> app.profile(surface.equals("Row popup") ? "gateway" : "staging")));
            SwingUtilities.invokeLater(() -> {
                var tree = app.factory.connectionTree;
                switch (surface) {
                    case "Enter" -> tree.getActionMap().get("activate-row")
                            .actionPerformed(new ActionEvent(tree, 0, "activate-row"));
                    case "Connections menu" -> menuItem(app.frame, "Open Session").doClick(0);
                    case "Profile button" -> buttons(app.frame).filter(button -> button.isShowing() && button.getText() != null
                                    && button.getText().startsWith("Open Session"))
                            .findFirst().orElseThrow().doClick(0);
                    case "External review" -> app.factory.reviewExternalConnection(app.frame,
                            ConnectionOpenIntent.parse("server:internal:staging"));
                    case "Double click" -> {
                        var bounds = tree.getPathBounds(tree.getSelectionPath());
                        tree.dispatchEvent(new MouseEvent(tree, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(), 0,
                                bounds.x + 4, bounds.y + 4, 2, false, MouseEvent.BUTTON1));
                    }
                    default -> {
                        var target = new TreePath(app.factory.findNode(app.profile("staging")).getPath());
                        var bounds = tree.getPathBounds(target);
                        var click = new MouseEvent(tree, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0,
                                bounds.x + 4, bounds.y + 4, 1, true, MouseEvent.BUTTON3);
                        tree.dispatchEvent(click);
                        var popup = (JPopupMenu) MenuSelectionManager.defaultManager().getSelectedPath()[0];
                        children(popup).filter(JMenuItem.class::isInstance).map(JMenuItem.class::cast)
                                .filter(item -> item.getText().startsWith("Open Session")).findFirst().orElseThrow().doClick(0);
                        popup.setVisible(false);
                    }
                }
            });
            if (surface.equals("External review")) {
                var review = app.dialog("Open Saved Connection");
                assertThat(edt(() -> children(review).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                        .findFirst().orElseThrow().getText())).isEqualTo("operator@staging.example.test:22");
                assertThat(connected).isEmpty();
                app.replaceFixtureHost("staging");
                app.answer(review, "Connect");
                app.answer(app.dialog("Open saved connection"), "OK");
                assertThat(connected).isEmpty();
                return;
            }
            await(() -> connected.contains("staging.example.test"));
            assertThat(connected).containsExactly("staging.example.test");
            assertThat(edt(() -> java.util.Arrays.stream(app.frame.getOwnedWindows()).noneMatch(java.awt.Window::isShowing))).isTrue();
        }
    }

    @Test
    void shouldFocusTheExistingProfileEditorFromItsPopupAndKeepDraftEdits() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            throw new AssertionError("Editing a profile must not open a session");
        })) {
            app.select(edt(() -> app.profile("staging")));
            var changed = edt(() -> children(app.frame).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                    .filter(field -> field.isShowing() && "staging.example.test".equals(field.getText())).findFirst().orElseThrow());
            edt(() -> {
                changed.setText("draft.example.test");
                var tree = app.factory.connectionTree;
                var bounds = tree.getPathBounds(tree.getSelectionPath());
                tree.dispatchEvent(new MouseEvent(tree, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0,
                        bounds.x + 4, bounds.y + 4, 1, true, MouseEvent.BUTTON3));
                var popup = (JPopupMenu) MenuSelectionManager.defaultManager().getSelectedPath()[0];
                children(popup).filter(JMenuItem.class::isInstance).map(JMenuItem.class::cast)
                        .filter(item -> "Edit Profile…".equals(item.getText())).findFirst().orElseThrow().doClick(0);
                popup.setVisible(false);
            });
            await(() -> java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() instanceof javax.swing.JTabbedPane);
            assertThat(edt(changed::isShowing)).isTrue();
            String preserved = edt(() -> changed.getText());
            assertThat(preserved).isEqualTo("draft.example.test");
        }
    }
}
