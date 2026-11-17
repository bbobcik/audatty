package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.session.ActiveSessionNode;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.app.gui.presentation.SessionOverviewWindow;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JList;
import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class SessionOverviewAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(ints = {2, 8, 32, 33})
    void shouldPreviewAndCancelWithoutSendingOrResizing(int count) throws Exception {
        var writes = new AtomicInteger();
        var resizes = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { writes.incrementAndGet(); }
            @Override public void resize(TerminalSize size) { resizes.incrementAndGet(); }
            @Override public void close() { }
        })) {
            app.open("gateway");
            edt(() -> {
                for (int index = 1; index < count; index++) {
                    app.factory.openSession(app.frame, app.profile("gateway"), () -> true, false);
                }
            });
            await(() -> app.sessions().count() == count && app.sessions().allMatch(
                    session -> session.status().connectionState() == SshConnectionState.CONNECTED));
            var original = edt(() -> app.sessions().min(Comparator.comparingLong(ActiveSessionNode::ordinal)).orElseThrow());
            var last = edt(() -> app.sessions().max(Comparator.comparingLong(ActiveSessionNode::ordinal)).orElseThrow());
            edt(() -> last.terminalPanel().acceptOutput("\u001B[?1049hDashboard fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            await(() -> last.terminalPanel().screen().alternateScreen());
            int beforeUserResize = resizes.get();
            edt(() -> app.frame.setSize(1210, 810));
            await(() -> resizes.get() > beforeUserResize);
            int initialResizes = resizes.get();

            openOverview(app);
            var overview = app.dialog("Session Overview");
            edt(() -> {
                var list = list(overview);
                assertThat(list.getModel().getSize()).isEqualTo(count);
                list.setSelectedIndex(count - 1);
                list.ensureIndexIsVisible(count - 1);
                assertThat(list.getSelectedValue().toString()).contains("Gateway #" + count);
                buttons(overview).filter(JCheckBox.class::isInstance)
                        .filter(button -> "List view".equals(button.getText())).findFirst().orElseThrow().doClick(0);
                assertThat(list.getSelectedValue().toString()).contains("Gateway #" + count);
            });
            app.answer(overview, "Cancel");
            await(() -> !overview.isShowing());
            assertThat(edt(() -> original.view().isShowing())).isTrue();
            assertThat(writes.get()).isZero();
            assertThat(resizes.get()).isEqualTo(initialResizes);

            openOverview(app);
            await(overview::isShowing);
            edt(() -> list(overview).setSelectedIndex(count - 1));
            app.answer(overview, "Activate Session");
            await(() -> last.view().isShowing() && !overview.isShowing());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReconcileAHighlightedCandidateAfterCloseOrReconnect(boolean reconnect) throws Exception {
        var attempts = new AtomicInteger();
        var writes = new AtomicInteger();
        var resizes = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            attempts.incrementAndGet();
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) { writes.incrementAndGet(); }
                @Override public void resize(TerminalSize size) { resizes.incrementAndGet(); }
                @Override public void close() {}
            };
        })) {
            app.useFixturePublicKey("staging");
            app.open("gateway");
            edt(() -> app.factory.openSession(app.frame, app.profile("staging"), () -> true, false));
            await(() -> app.sessions().count() == 2 && app.sessions().allMatch(
                    session -> session.status().connectionState() == SshConnectionState.CONNECTED));
            var original = edt(() -> app.sessions().filter(session -> session.title().equals("Gateway")).findFirst().orElseThrow());
            var candidate = edt(() -> app.sessions().filter(session -> session.title().equals("Staging")).findFirst().orElseThrow());
            int beforeResize = resizes.get();
            edt(() -> app.frame.setSize(1210, 810));
            await(() -> resizes.get() > beforeResize);
            openOverview(app);
            var overview = app.dialog("Session Overview");
            var list = edt(() -> list(overview));
            int resizeBaseline = resizes.get();
            edt(() -> list.setSelectedIndex(1));
            assertThat(edt(() -> selectedId(list))).isEqualTo(candidate.id());

            if (reconnect) {
                edt(() -> app.factory.reconnectSession(candidate, () -> true));
                await(() -> attempts.get() == 3 && candidate.status().connectionState() == SshConnectionState.CONNECTED);
                assertThat(edt(() -> selectedId(list))).isEqualTo(candidate.id());
                assertThat(edt(() -> list.getModel().getSize())).isEqualTo(2);
            } else {
                edt(() -> app.factory.closeSession(candidate));
                await(() -> list.getModel().getSize() == 1 && list.isSelectionEmpty());
                edt(() -> list.getActionMap().get("activate")
                        .actionPerformed(new java.awt.event.ActionEvent(list, java.awt.event.ActionEvent.ACTION_PERFORMED, "activate")));
                assertThat(edt(overview::isShowing)).isTrue();
                assertThat(edt(() -> buttons(overview).filter(button -> "Activate Session".equals(button.getText()))
                        .noneMatch(button -> button.isEnabled()))).isTrue();
            }
            app.answer(overview, "Cancel");
            await(() -> !overview.isShowing());
            assertThat(edt(original.view()::isShowing)).isTrue();
            assertThat(writes.get()).isZero();
            assertThat(resizes.get()).isEqualTo(resizeBaseline);
            openOverview(app);
            await(overview::isShowing);
            assertThat(edt(() -> selectedId(list))).isEqualTo(original.id());
            app.answer(overview, "Cancel");
        }
    }

    private static String selectedId(JList<?> list) {
        return ((SessionOverviewWindow.Entry) list.getSelectedValue()).id();
    }

    private static void openOverview(GuiWorkspaceFixture app) {
        SwingUtilities.invokeLater(() -> menuItem(app.frame, "Session Overview…").doClick(0));
    }

    private static JList<?> list(JDialog overview) {
        return children(overview).filter(JList.class::isInstance).map(JList.class::cast).findFirst().orElseThrow();
    }
}
