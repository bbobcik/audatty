package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.TerminalThemeName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JLabel;
import javax.swing.AbstractButton;
import javax.swing.JTabbedPane;
import javax.swing.SwingUtilities;
import java.nio.file.Path;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class CompactWorkspaceAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldKeepConnectionsCommandsOnTheLeftStripAndDisableUnavailableEdits() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            throw new AssertionError("Unexpected connection");
        })) {
            edt(() -> {
                var strip = children(app.frame).filter(component -> component.getAccessibleContext() != null
                        && "Workspace controls".equals(component.getAccessibleContext().getAccessibleName()))
                        .findFirst().orElseThrow();
                var controls = buttons(strip).toList();
                assertThat(controls).allMatch(AbstractButton::isShowing)
                        .extracting(button -> button.getAccessibleContext().getAccessibleName())
                        .contains("Connections", "Session Overview", "Compact Mode", "New Connection",
                                "Find Saved Connections", "Add Profile", "Add Group", "Duplicate", "Move Up", "Move Down");
                var group = controls.stream().filter(button -> "Add Group".equals(button.getAccessibleContext().getAccessibleName()))
                        .findFirst().orElseThrow();
                app.select(app.profile("gateway"));
                app.factory.connectionTree.setSelectionPath(app.factory.connectionTree.getSelectionPath().getParentPath());
                assertThat(group.isEnabled()).isTrue();
                menuItem(app.frame, "Connections").doClick(0);
                assertThat(group.isShowing()).isTrue();
                assertThat(group.isEnabled()).isFalse();
                assertThat(controls).filteredOn(button -> "New Connection".equals(button.getAccessibleContext().getAccessibleName())
                        || "Find Saved Connections".equals(button.getAccessibleContext().getAccessibleName()))
                        .hasSize(2).allMatch(AbstractButton::isEnabled);
                menuItem(app.frame, "Connections").doClick(0);
                assertThat(group.isEnabled()).isTrue();
            });
        }
    }

    @Test
    void shouldReclaimTerminalAreaAndRestoreThePreviousChrome() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) {}
            @Override public void resize(TerminalSize size) {}
            @Override public void close() {}
        })) {
            LocalEnvironmentSettings.write("server:internal:gateway", ExecutionContext.Environment.PRODUCTION);
            edt(() -> app.frame.setSize(920, 560));
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            assertThat(edt(() -> session.terminalPanel().getVisibleRect().width)).isGreaterThanOrEqualTo(600);

            var connections = edt(() -> buttons(app.frame).filter(javax.swing.JToggleButton.class::isInstance).filter(button ->
                    "Connections".equals(button.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow());
            assertThat(edt(connections::isFocusable)).isTrue();
            edt(() -> connections.doClick(0));
            await(() -> !app.factory.connectionTree.isShowing() && connections.isShowing() && session.view().isShowing());
            edt(() -> connections.doClick(0));
            await(() -> app.factory.connectionTree.isShowing());

            edt(() -> menuItem(app.frame, "Compact Mode").doClick(0));
            await(() -> !app.factory.connectionTree.isShowing()
                    && session.terminalPanel().getVisibleRect().width >= app.frame.getContentPane().getWidth() * 9 / 10);
            edt(() -> app.frame.setSize(640, 420));
            await(() -> app.frame.getWidth() == 640);
            edt(() -> {
                var labels = children(session.view()).filter(JLabel.class::isInstance).map(JLabel.class::cast).toList();
                assertThat(labels).anyMatch(label -> "PROD".equals(label.getText()));
                assertThat(labels.stream().filter(label -> label.getToolTipText() != null && label.getToolTipText().startsWith("Keyboard"))).allMatch(label ->
                        session.view().getVisibleRect().contains(SwingUtilities.convertRectangle(label.getParent(), label.getBounds(), session.view())));
            });
            edt(() -> menuItem(app.frame, "Compact Mode").doClick(0));
            await(() -> app.factory.connectionTree.isShowing());
            assertThat(edt(() -> menuItem(app.frame, "Status Bar").isSelected())).isTrue();
        }
    }

    @Test
    void shouldSaveWorkspaceAndTerminalChoicesFromTheSameSettingsDialog() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) {}
            @Override public void resize(TerminalSize size) {}
            @Override public void close() {}
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Settings…").doClick(0));
            var dialog = app.dialog("Settings");
            edt(() -> {
                var tabs = children(dialog).filter(JTabbedPane.class::isInstance).map(JTabbedPane.class::cast)
                        .findFirst().orElseThrow();
                assertThat(tabs.getTitleAt(tabs.getSelectedIndex())).isEqualTo("Appearance");
                buttons(tabs.getSelectedComponent()).filter(button -> "Light".equals(button.getText()))
                        .findFirst().orElseThrow().doClick(0);
                var paddingLabel = children(tabs.getSelectedComponent()).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                        .filter(label -> "Terminal padding (px)".equals(label.getText())).findFirst().orElseThrow();
                ((javax.swing.JTextField) paddingLabel.getLabelFor()).setText("12");
                tabs.setSelectedIndex(tabs.indexOfTab("Workspace"));
                for (String caption : new String[]{"Show Connections", "Show status bar", "Remember expanded branches",
                        "Show one alias per OpenSSH host"}) {
                    buttons(tabs.getSelectedComponent()).filter(button -> caption.equals(button.getText()))
                            .findFirst().orElseThrow().doClick(0);
                }
            });
            app.answer(dialog, "Save");
            await(() -> !dialog.isShowing() && !app.factory.connectionTree.isShowing());
            assertThat(edt(session.view()::isShowing)).isTrue();
            var saved = new ApplicationSettingsStore(app.settingsFile, new cz.auderis.audatty.settings.SettingsJsonMapper()).load();
            assertThat(saved.terminalPreferences().theme()).isEqualTo(TerminalThemeName.LIGHT);
            assertThat(saved.terminalPreferences().padding()).isEqualTo(12);
            assertThat(edt(() -> session.terminalPanel().preferences().padding())).isEqualTo(12);
            assertThat(saved.uiLayoutSettings().chromeVisibility().manager()).isFalse();
            assertThat(saved.uiLayoutSettings().chromeVisibility().detailedStatus()).isFalse();
            assertThat(saved.uiLayoutSettings().rememberConnectionTreeExpansion()).isTrue();
            assertThat(saved.uiLayoutSettings().showFirstOpenSshAliasOnly()).isTrue();
        }
    }
}
