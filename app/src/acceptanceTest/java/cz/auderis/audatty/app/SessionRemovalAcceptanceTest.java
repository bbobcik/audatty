package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.SwingUtilities;
import javax.swing.tree.TreePath;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.await;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.edt;
import static org.assertj.core.api.Assertions.assertThat;

class SessionRemovalAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldRetireAnAcceptedLiveSessionExactlyOnce() throws Exception {
        var closed = new ConcurrentLinkedQueue<String>();
        var release = new CountDownLatch(1);
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) ->
                session(parameters.host(), closed, release))) {
            app.open("gateway");
            app.open("staging");
            await(() -> app.sessions().count() == 2
                    && app.sessions().allMatch(node -> node.status.connectionState() == SshConnectionState.CONNECTED));
            var gateway = edt(() -> app.sessions().filter(node -> node.title.equals("Gateway")).findFirst().orElseThrow());
            edt(() -> GuiWorkspaceFixture.menuItem(app.frame, "Connection Editing Toolbar").doClick(0));
            edt(() -> app.factory.connectionTree.setSelectionPath(new TreePath(app.factory.findNode(gateway).getPath())));
            SwingUtilities.invokeLater(() -> GuiWorkspaceFixture.buttons(app.frame)
                    .filter(button -> button.isShowing() && button.isEnabled() && ("Delete".equals(button.getText())
                            || button.getText().startsWith("Close Session")))
                    .findFirst().orElseThrow().doClick(0));
            app.answer(app.dialog("Close Session"), "Yes");

            await(() -> closed.contains("gateway.example.test"));
            assertThat(edt(() -> app.factory.findNode(gateway))).isNotNull();
            assertThat(closed).containsExactly("gateway.example.test");
            release.countDown();
            await(() -> app.factory.findNode(gateway) == null);
        } finally {
            release.countDown();
        }
    }

    @Test
    void shouldPreserveProfileAndSessionWhenRemovalIsCancelled() throws Exception {
        var closed = new ConcurrentLinkedQueue<String>();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) ->
                session(parameters.host(), closed, new CountDownLatch(0)))) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status.connectionState() == SshConnectionState.CONNECTED));
            byte[] before = Files.readAllBytes(app.settingsFile);
            var profile = edt(() -> app.profile("gateway"));
            edt(() -> GuiWorkspaceFixture.menuItem(app.frame, "Connection Editing Toolbar").doClick(0));
            app.select(profile);
            app.clickLater("Remove Profile…");
            app.answer(app.dialog("Remove Profile"), "Cancel");
            await(() -> app.frame.getOwnedWindows().length == 0 || java.util.Arrays.stream(app.frame.getOwnedWindows())
                    .noneMatch(java.awt.Window::isShowing));
            assertThat(closed).isEmpty();
            assertThat(Files.readAllBytes(app.settingsFile)).isEqualTo(before);
            assertThat(edt(() -> app.factory.findNode(profile))).isNotNull();
            assertThat(edt(() -> app.sessions().count())).isEqualTo(1);
        }
    }

    private static SshShellSession session(String host, ConcurrentLinkedQueue<String> closed, CountDownLatch release) {
        return new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { }
            @Override public void resize(TerminalSize newSize) { }
            @Override public void close() throws java.io.IOException {
                closed.add(host);
                try {
                    release.await();
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    throw new java.io.IOException(failure);
                }
            }
        };
    }
}
