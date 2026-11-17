package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.presentation.PresentationWindow;

import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.NodeIcon;
import cz.auderis.audatty.app.gui.connection.NodeIconKind;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.border.LineBorder;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.Color;
import java.awt.Window;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionAppearanceAcceptanceTest {
    @TempDir Path home;

    @Test
    void foldersAndUnclassifiedProfilesHaveNeutralIconsWithDistinctShapes() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            throw new AssertionError("Rendering a saved profile must not connect");
        })) {
            edt(() -> {
                var tree = app.factory.connectionTree;
                var row = app.factory.findNode(app.profile("gateway"));
                var renderer = tree.getCellRenderer();
                var folder = (NodeIcon) ((JLabel) renderer.getTreeCellRendererComponent(tree, row.getParent(),
                        false, false, false, 0, false)).getIcon();
                var profile = (NodeIcon) ((JLabel) renderer.getTreeCellRendererComponent(tree, row,
                        false, false, true, 1, false)).getIcon();
                assertThat(folder.kind()).isEqualTo(NodeIconKind.GROUP);
                assertThat(profile.kind()).isEqualTo(NodeIconKind.SERVER);
                assertThat(folder.color()).isEqualTo(profile.color());
                assertThat(profile.color().getRed()).isEqualTo(profile.color().getGreen())
                        .isEqualTo(profile.color().getBlue());
            });
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldShowProductionBesideALongRouteAndAnInheritedBorder(boolean terminalFocused) throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { }
            @Override public void resize(TerminalSize size) { }
            @Override public void close() { }
        })) {
            LocalEnvironmentSettings.write("server:internal:gateway", ExecutionContext.Environment.PRODUCTION);
            String host = "production-gateway-primary.us-east-1.network-operations.example.test";
            Color inherited = Color.decode("#246DDD");
            edt(() -> {
                var node = app.profile("gateway");
                var group = (GroupNode) ((DefaultMutableTreeNode) app.factory.findNode(node).getParent()).getUserObject();
                group.terminalPreferences(new InheritableTerminalPreferences(
                        null, null, null, null, null, null, null, "#246DDD", 3, null, null));
                var original = node.profile();
                node.profile(new SavedServerProfile(original.id(), original.name(), host, original.port(),
                        "operations-oncall", original.authentication(), original.privateKeyFile(),
                        original.startupCommand(), original.terminalPreferences()));
                app.frame.setSize(920, 560);
            });
            app.open("gateway");
            await(() -> app.sessions().anyMatch(n -> n.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            var badge = edt(() -> label(session.view(), "PROD"));
            assertThat(edt(() -> badge.getAccessibleContext().getAccessibleName())).isEqualTo("Production");
            assertThat(edt(() -> session.terminalPanel().preferences().borderColor())).isEqualTo(inherited);
            assertThat(edt(() -> session.view().getBorder()))
                    .isInstanceOfSatisfying(LineBorder.class, border -> assertThat(border.getLineColor()).isNotEqualTo(inherited));
            assertThat(edt(() -> app.frame.getRootPane().getVisibleRect().contains(SwingUtilities.convertRectangle(
                    badge.getParent(), badge.getBounds(), app.frame.getRootPane())))).isTrue();
            String cue = terminalFocused ? "Keyboard input" : "Keyboard input elsewhere";
            if (!terminalFocused) edt(() -> app.factory.connectionTree.requestFocusInWindow());
            await(() -> children(session.view()).filter(javax.swing.JButton.class::isInstance)
                    .anyMatch(button -> "Session input mode".equals(button.getAccessibleContext().getAccessibleName())
                            && button.getAccessibleContext().getAccessibleDescription().endsWith(" · " + cue)));
            assertThat(edt(() -> children(session.view()).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                    .anyMatch(label -> label.getToolTipText() != null && label.getToolTipText().contains(host)))).isTrue();
            edt(() -> session.terminalPanel().acceptOutput("\u001b[31mFixture\u001b[0m".getBytes(StandardCharsets.UTF_8)));
            await(() -> "F".equals(session.terminalPanel().screen().cellAt(0, 0).text()));
            var initialGlyph = edt(() -> session.terminalPanel().screen().cellAt(0, 0));
            var initialGrid = edt(session.terminalPanel()::currentTerminalSize);
            edt(() -> menuItem(app.frame, "Presentation Mode").doClick(0));
            await(PresentationWindow::isPresenting);
            var mirror = edt(() -> Arrays.stream(Window.getWindows()).filter(Window::isShowing)
                    .filter(PresentationWindow.class::isInstance).findFirst().orElseThrow());
            assertThat(edt(() -> label(mirror, "PROD"))).isNotNull();
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Set Profile Environment…").doClick(0));
            var review = app.dialog("Profile Environment");
            edt(() -> children(review).filter(JComboBox.class::isInstance).map(JComboBox.class::cast)
                    .findFirst().orElseThrow().setSelectedItem(ExecutionContext.Environment.TEST));
            app.answer(review, "OK");
            await(() -> "TEST".equals(badge.getText()));
            assertThat(edt(() -> label(mirror, "TEST"))).isNotNull();
            assertThat(edt(() -> session.terminalPanel().preferences().borderColor())).isEqualTo(inherited);
            assertThat(edt(session.terminalPanel()::currentTerminalSize)).isEqualTo(initialGrid);
            assertThat(edt(() -> session.terminalPanel().screen().cellAt(0, 0))).isEqualTo(initialGlyph);
            assertThat(edt(session::toString)).contains("Gateway #1").doesNotContain("TEST");
            edt(() -> {
                var tree = app.factory.connectionTree;
                var renderer = tree.getCellRenderer();
                var row = (JLabel) renderer.getTreeCellRendererComponent(tree, app.factory.findNode(session), false, false, true, 0, false);
                assertThat(row.getText()).isEqualTo(session.displayLabel());
                var profile = (JLabel) renderer.getTreeCellRendererComponent(tree, app.factory.findNode(app.profile("gateway")),
                        false, false, false, 0, false);
                var testIcon = profile.getIcon();
                assertThat(profile.getToolTipText()).contains("Test");
                var other = (JLabel) renderer.getTreeCellRendererComponent(tree, app.factory.findNode(app.profile("staging")),
                        false, false, true, 0, false);
                assertThat(other.getIcon()).isNotEqualTo(testIcon);
            });
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Set Profile Environment…").doClick(0));
            var clear = app.dialog("Profile Environment");
            edt(() -> children(clear).filter(JComboBox.class::isInstance).map(JComboBox.class::cast)
                    .findFirst().orElseThrow().setSelectedItem(ExecutionContext.Environment.UNSPECIFIED));
            app.answer(clear, "OK");
            await(() -> !badge.isVisible());
        } finally {
            edt(PresentationWindow::stopPresenting);
        }
    }

    private static JLabel label(java.awt.Component view, String text) {
        return children(view).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                .filter(label -> text.equals(label.getText())).findFirst().orElseThrow();
    }
}
