package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JDialog;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.Window;
import java.net.ConnectException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionRetryAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @CsvSource({"notice,false", "menu,false", "notice,true", "menu,true"})
    void retriesAFailedFirstConnectionFromTheCurrentProfile(String route, boolean hostEdited) throws Exception {
        var hosts = new CopyOnWriteArrayList<String>();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            hosts.add(parameters.host());
            if (hosts.size() == 1) throw new ConnectException("Connection refused");
            return new ConnectedSession();
        })) {
            app.open("gateway");
            await(() -> notice(app) != null);
            var failed = edt(() -> app.sessions().findFirst().orElseThrow());
            if (hostEdited) app.replaceFixtureHost("gateway");

            if (route.equals("notice")) {
                app.answer(edt(() -> notice(app)), "Retry");
            } else {
                var item = edt(() -> menuItem(app.frame, "Reconnect Gateway #1"));
                assertThat(edt(item::isEnabled)).isTrue();
                javax.swing.SwingUtilities.invokeLater(() -> item.doClick(0));
            }

            await(() -> app.sessions().count() == 1 && app.sessions()
                    .allMatch(session -> session.status().connectionState() == SshConnectionState.CONNECTED));
            var connected = edt(() -> app.sessions().findFirst().orElseThrow());
            assertThat(connected == failed).isEqualTo(!hostEdited);
            assertThat(hosts).containsExactly("gateway.example.test",
                    hostEdited ? "replaced.example.test" : "gateway.example.test");
            assertThat(edt(connected::destinationLabel)).contains(hosts.getLast());
        }
    }

    @Test
    void escapeDismissesTheFailureNotice() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> {
            throw new ConnectException("Connection refused");
        })) {
            app.open("gateway");
            await(() -> notice(app) != null);
            edt(() -> {
                var root = notice(app).getRootPane();
                assertThat(root.getDefaultButton().getText()).isEqualTo("Dismiss");
                root.getActionForKeyStroke(javax.swing.KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0))
                        .actionPerformed(new java.awt.event.ActionEvent(root, 0, ""));
                assertThat(notice(app)).isNull();
            });
        }
    }

    @Test
    void namesAndMarksTheDisplayedSessionWhileAnotherRowIsHighlighted() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (_, _, _) -> new ConnectedSession())) {
            for (var profile : List.of("gateway", "staging")) {
                app.open(profile);
                await(() -> app.sessions().anyMatch(session -> session.displayLabel().toLowerCase().startsWith(profile)
                        && session.status().connectionState() == SshConnectionState.CONNECTED));
            }
            var sessions = edt(() -> app.sessions().sorted(java.util.Comparator.comparingLong(ActiveSessionNode::ordinal)).toList());
            edt(() -> app.factory.connectionTree.setSelectionPath(
                    new javax.swing.tree.TreePath(app.factory.findNode(sessions.getFirst()).getPath())));

            edt(() -> {
                assertThat(menuItem(app.frame, "Disconnect Staging #2").isEnabled()).isTrue();
                assertThat(menuItem(app.frame, "Close Staging #2").isEnabled()).isTrue();
            });
            assertThat(edt(() -> bold(app, sessions.getFirst()))).isFalse();
            assertThat(edt(() -> bold(app, sessions.getLast()))).isTrue();
        }
    }

    private static boolean bold(GuiWorkspaceFixture app, ActiveSessionNode session) {
        JTree tree = app.factory.connectionTree;
        DefaultMutableTreeNode node = app.factory.findNode(session);
        var cell = tree.getCellRenderer().getTreeCellRendererComponent(tree, node, false, true, true, 0, false);
        assertThat(cell.getAccessibleContext().getAccessibleName().contains("Displayed")).isEqualTo(cell.getFont().isBold());
        return cell.getFont().isBold();
    }

    private static JDialog notice(GuiWorkspaceFixture app) {
        return Arrays.stream(app.frame.getOwnedWindows()).filter(Window::isShowing)
                .filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.getTitle().startsWith("Gateway #1")).findFirst().orElse(null);
    }

    private static final class ConnectedSession implements SshShellSession {
        @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
        @Override public void write(byte[] bytes) { }
        @Override public void resize(TerminalSize size) { }
        @Override public void close() { }
    }
}
