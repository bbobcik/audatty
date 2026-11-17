package cz.auderis.audatty.app;

import com.google.inject.Guice;
import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.settings.SshConfigVirtualSource;
import cz.auderis.audatty.test.SwingTestSupport;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class TerminalVisualPreferencesAcceptanceTest {
    @TempDir Path home;

    enum Target { LEGACY_GROUP, LOCAL_PROFILE, OPENSSH_OVERLAY, DUPLICATE_PROFILE, FAILED_SAVE }

    @ParameterizedTest
    @EnumSource(Target.class)
    void revertsDraftAndPersistsOnlyTheAddressedVisualSettings(Target target) throws Exception {
        String previousHome = System.getProperty("user.home");
        System.setProperty("user.home", home.toString());
        try {
            var settingsPath = prepareSettings(target);
            Path config = Files.createDirectories(home.resolve(".ssh")).resolve("config");
            String source = """
                    Host deploy
                      HostName remote.example
                      User remote
                      Port 2222
                    Host unused
                      HostName unused.example
                    """;
            Files.writeString(config, source);
            var injector = Guice.createInjector(new AudattyModule(settingsPath.getParent()));
            var store = injector.getInstance(ApplicationSettingsStore.class);
            var original = store.load();
            var before = Files.readString(settingsPath);
            SwingTestSupport.runOnEdtAndWait(() -> {
                injector.getInstance(LookAndFeelInstaller.class).install();
                var frame = injector.getInstance(MainWindowFactory.class).create();
                frame.setVisible(true);
                try {
                    var tree = find(frame, JTree.class, item -> true);
                    var root = (DefaultMutableTreeNode) tree.getModel().getRoot();
                    var nodes = root.preorderEnumeration().asIterator();
                    while (nodes.hasNext()) {
                        var node = (DefaultMutableTreeNode) nodes.next();
                        Object value = node.getUserObject();
                        boolean selected = switch (target) {
                            case LEGACY_GROUP -> value instanceof GroupNode group && group.id().equals("team");
                            case OPENSSH_OVERLAY -> value instanceof ServerNode server && server.sourceId().equals("ssh-config")
                                    && server.profile().name().equals("deploy");
                            default -> value instanceof ServerNode server && server.persisted()
                                    && server.profile().name().equals("deploy");
                        };
                        if (selected) {
                            tree.setSelectionPath(new TreePath(node.getPath()));
                            break;
                        }
                    }
                    var tabs = find(frame, JTabbedPane.class, pane -> pane.indexOfTab("Appearance") >= 0);
                    JTextField otherDraft = null;
                    if (target == Target.LEGACY_GROUP) {
                        otherDraft = find(tabs.getComponentAt(tabs.indexOfTab("General")), JTextField.class,
                                field -> field.getText().equals("Team"));
                        otherDraft.setText("Unsaved group name");
                    }
                    tabs.setSelectedIndex(tabs.indexOfTab("Appearance"));
                    var save = find(frame, JButton.class, button -> "Save All".equals(button.getText()));
                    var revert = find(frame, JButton.class, button -> "Revert All".equals(button.getText()));
                    if (target == Target.DUPLICATE_PROFILE) {
                        assertThat(save.isEnabled()).isFalse();
                        assertThat(revert.isEnabled()).isFalse();
                        return;
                    }
                    var visual = tabs.getSelectedComponent();
                    var font = find(visual, JTextField.class, field -> field.getText().equals(
                            target == Target.LEGACY_GROUP ? "Group font" : target == Target.OPENSSH_OVERLAY ? "Overlay font" : "Local font"));
                    var tint = find(visual, JTextField.class, field -> field.getText().equals("70"));
                    String originalFont = font.getText();
                    font.setText(Font.DIALOG_INPUT);
                    tint.setText("45");
                    assertContents(settingsPath, before);
                    revert.doClick(0);
                    assertThat(font.getText()).isEqualTo(originalFont);
                    assertThat(tint.getText()).isEqualTo("70");
                    assertContents(settingsPath, before);
                    font.setText(Font.MONOSPACED);
                    if (target == Target.FAILED_SAVE) {
                        write(settingsPath, "{");
                        var dismissed = new java.util.concurrent.atomic.AtomicBoolean();
                        var dismissFailure = new javax.swing.Timer(20, event -> {
                            for (var window : java.awt.Window.getWindows()) {
                                if (window instanceof javax.swing.JDialog dialog && dialog.isShowing()
                                        && "Save configuration".equals(dialog.getTitle())) {
                                    dismissed.set(true);
                                    dialog.dispose();
                                }
                            }
                        });
                        try {
                            dismissFailure.start();
                            save.doClick(0);
                            assertThat(dismissed).isTrue();
                            assertThat(font.getText()).isEqualTo(Font.MONOSPACED);
                            var node = (DefaultMutableTreeNode) tree.getLastSelectedPathComponent();
                            var selected = (ServerNode) node.getUserObject();
                            assertThat(selected.profile().terminalPreferences().fontFamily()).isEqualTo(originalFont);
                            assertContents(settingsPath, "{");
                        } finally {
                            dismissFailure.stop();
                            write(settingsPath, before);
                        }
                    }
                    save.doClick(0);
                    assertThat(find(frame, JTabbedPane.class, pane -> pane.indexOfTab("Appearance") >= 0)).isSameAs(tabs);
                    assertThat(tabs.getSelectedComponent()).isSameAs(visual);
                    find(visual, JLabel.class, label -> label.getText().startsWith(Font.MONOSPACED + " "));
                    if (otherDraft != null) {
                        assertThat(otherDraft.getText()).isEqualTo("Team");
                        tabs.setSelectedIndex(tabs.indexOfTab("Terminal"));
                        var pastePolicy = find(tabs.getSelectedComponent(), JComboBox.class, box -> true);
                        pastePolicy.setSelectedItem(PastePolicy.REJECT_MULTILINE);
                        save.doClick(0);
                    }
                } finally {
                    frame.dispose();
                }
            });
            assertThat(Files.readString(config)).isEqualTo(source);
            if (target == Target.DUPLICATE_PROFILE) {
                assertContents(settingsPath, before);
                return;
            }
            var saved = store.load();
            var group = saved.rootGroup().groups().getFirst();
            var originalGroup = original.rootGroup().groups().getFirst();
            var profile = group.servers().getFirst();
            var originalProfile = originalGroup.servers().getFirst();
            assertThat(profile.startupCommand()).isEqualTo("fixture-startup");
            assertThat(profile.terminalPreferences().pastePolicy()).isEqualTo(PastePolicy.PASTE_IMMEDIATELY);
            assertThat(profile.terminalPreferences().parserPluginId()).isEqualTo("fixture-parser");
            if (target == Target.LEGACY_GROUP) {
                assertThat(group.terminalPreferences().fontFamily()).isEqualTo(Font.MONOSPACED);
                assertThat(group.name()).isEqualTo("Team");
                assertThat(group.terminalPreferences().tintStrength()).isEqualTo(70);
                assertThat(group.terminalPreferences().pastePolicy()).isEqualTo(PastePolicy.REJECT_MULTILINE);
                assertThat(profile).isEqualTo(originalProfile);
                assertThat(EffectiveConnectionSettings.resolve(saved, List.of(group), group.servers().get(1))
                        .terminalPreferences().fontFamily()).isEqualTo(Font.MONOSPACED);
                assertThat(Files.readString(settingsPath)).contains("\"configurationTree\"");
            } else {
                assertThat(group.terminalPreferences()).isEqualTo(originalGroup.terminalPreferences());
                var overlay = saved.configurationTree().overlay("ssh-config", "deploy").orElseThrow();
                assertThat(overlay.terminalPreferences().fontFamily())
                        .isEqualTo(target == Target.OPENSSH_OVERLAY ? Font.MONOSPACED : "Overlay font");
                assertThat(overlay.terminalPreferences().tintStrength()).isEqualTo(70);
                assertThat(overlay.presentationTitle()).isEqualTo("Review target");
                assertThat(saved.configurationTree().overlay("ssh-config", "offline"))
                        .isEqualTo(original.configurationTree().overlay("ssh-config", "offline"));
                assertThat(saved.configurationTree().overlay("ssh-config", "unused")).isEmpty();
                var imported = new SshConfigVirtualSource(config).load().getFirst().toProfile(overlay);
                assertThat(imported.host()).isEqualTo("remote.example");
                assertThat(imported.port()).isEqualTo(2222);
                assertThat(imported.username()).isEqualTo("remote");
                assertThat(EffectiveConnectionSettings.resolve(saved, List.of(), imported).terminalPreferences().fontFamily())
                        .isEqualTo(target == Target.OPENSSH_OVERLAY ? Font.MONOSPACED : "Overlay font");
                assertThat(EffectiveConnectionSettings.resolve(saved, List.of(group), profile).terminalPreferences().fontFamily())
                        .isEqualTo(target == Target.OPENSSH_OVERLAY ? "Local font" : Font.MONOSPACED);
            }
        } finally {
            System.setProperty("user.home", previousHome);
        }
    }

    private Path prepareSettings(Target target) throws IOException {
        var settingsPath = Files.createDirectories(home.resolve(".audatty")).resolve("settings.json");
        String profile = """
                {"id":"ssh-config:deploy","name":"deploy","host":"local.example","port":22,"username":"local",
                 "startupCommand":"fixture-startup","terminalPreferences":{"fontFamily":"Local font",
                   "tintStrength":70,"pastePolicy":"PASTE_IMMEDIATELY","parserPluginId":"fixture-parser"}}
                """;
        String sibling = """
                {"id":"inherited","name":"Inherited","host":"inherited.example","port":22}
                """;
        String root = """
                {"id":"root","name":"Connections","groups":[{"id":"team","name":"Team",
                  "terminalPreferences":{"fontFamily":"Group font","tintStrength":70},
                  "servers":[%s]}]}
                """.formatted(profile + "," + (target == Target.DUPLICATE_PROFILE ? profile : sibling));
        String tree = target == Target.LEGACY_GROUP ? "\"rootGroup\":" + root : """
                "configurationTree":{"version":2,"sources":[
                  {"id":"internal","name":"Audatty","type":"INTERNAL","enabled":true,"rootGroup":%s},
                  {"id":"ssh-config","name":"OpenSSH config","type":"SSH_CONFIG","enabled":true}],
                  "virtualServerOverlays":[
                    {"sourceId":"ssh-config","serverKey":"deploy","presentationTitle":"Review target",
                     "terminalPreferences":{"fontFamily":"Overlay font","tintStrength":70}},
                    {"sourceId":"ssh-config","serverKey":"offline","presentationTitle":"Offline target",
                     "terminalPreferences":{"fontFamily":"Offline font"}}]}
                """.formatted(root);
        return Files.writeString(settingsPath, "{\"applicationName\":\"Visual fixture\",\"lastPort\":22," + tree + "}");
    }

    private static void assertContents(Path path, String expected) {
        try {
            assertThat(Files.readString(path)).isEqualTo(expected);
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
    }

    private static void write(Path path, String content) {
        try {
            Files.writeString(path, content);
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
    }

    private static <T extends Component> T find(Component parent, Class<T> type, Predicate<T> match) {
        return components(parent).filter(type::isInstance).map(type::cast).filter(match).findFirst().orElseThrow();
    }

    private static Stream<Component> components(Component component) {
        return component instanceof Container container
                ? Stream.concat(Stream.of(component), Arrays.stream(container.getComponents())
                        .flatMap(TerminalVisualPreferencesAcceptanceTest::components))
                : Stream.of(component);
    }
}
