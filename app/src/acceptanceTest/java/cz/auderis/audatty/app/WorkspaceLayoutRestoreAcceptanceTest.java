package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class WorkspaceLayoutRestoreAcceptanceTest {
    @TempDir Path home;

    @Test
    void shouldReviewEachSlotAndKeepLiveContextThroughAPartialRestore() throws Exception {
        var connections = new ConcurrentLinkedQueue<String>();
        var closes = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            connections.add(parameters.host());
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) {}
                @Override public void resize(TerminalSize size) {}
                @Override public void close() { closes.incrementAndGet(); }
            };
        })) {
            app.open("staging");
            await(() -> app.sessions().anyMatch(n -> n.status.connectionState() == SshConnectionState.CONNECTED));
            var previous = edt(() -> app.sessions().findFirst().orElseThrow());
            var layout = new WorkspaceLayout(List.of(
                    new WorkspaceLayout.Slot("logs", "server:internal:gateway", new WindowPlacement("unavailable", 30, 45, 700, 420, false)),
                    new WorkspaceLayout.Slot("missing", "server:internal:missing", null),
                    new WorkspaceLayout.Slot("declined", "server:internal:staging", null),
                    new WorkspaceLayout.Slot("control", "server:internal:gateway", null)),
                    "control", null, null, UiLayoutSettings.ChromeVisibility.defaults(), null, 280);

            var store = new WorkspaceProfiles(app.settingsFile.getParent(), new cz.auderis.audatty.settings.SettingsJsonMapper());
            store.replace(null, WorkspaceProfileMigration.fromLayout("Operations", layout));
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Open Workspace…").doClick(0));
            app.answer(app.dialog("Open Workspace"), "Open");
            app.answer(app.dialog("Restore Workspace Profile"), "Review Connections");
            respond(app, "Connect", previous);
            respond(app, "Cancel", previous);
            respond(app, "Connect", previous);
            var result = app.dialog("Workspace Restore Result");
            String text = edt(() -> children(result).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .findFirst().orElseThrow().getText());
            assertThat(text).contains("logs · opened Gateway #2", "missing · profile unavailable", "declined · connection skipped",
                    "control · opened Gateway #3");
            await(() -> connections.size() == 3);
            assertThat(connections).containsExactly("staging.example.test", "gateway.example.test", "gateway.example.test");
            var logs = edt(() -> app.sessions().filter(n -> "logs".equals(n.roleLabel())).findFirst().orElseThrow());
            await(() -> logs.status.connectionState() == SshConnectionState.CONNECTED);
            assertThat(edt(() -> app.factory.windowFor(logs))).isNotSameAs(app.frame);
            assertThat(edt(previous.view()::isShowing)).isTrue();
            assertThat(edt(() -> app.sessions().filter(n -> n == previous).count())).isEqualTo(1);
            assertThat(previous.status.connectionState()).isEqualTo(SshConnectionState.CONNECTED);
            assertThat(closes).hasValue(0);
            app.answer(result, "OK");
        }
    }

    @Test
    void shouldRejectAPendingSlotWhenItsProfileChangesDuringReview() throws Exception {
        var connectorCalls = new AtomicInteger();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            connectorCalls.incrementAndGet();
            throw new AssertionError("An obsolete layout review must not open a connection");
        })) {
            var layout = new WorkspaceLayout(List.of(new WorkspaceLayout.Slot("control", "server:internal:gateway", null)),
                    "control", null, null, UiLayoutSettings.ChromeVisibility.defaults(), null, 280);
            SwingUtilities.invokeLater(() -> app.factory.openWorkspace(app.frame,
                    WorkspaceProfileMigration.fromLayout("Operations", layout), false));
            app.answer(app.dialog("Restore Workspace Profile"), "Review Connections");
            var review = app.dialog("Open Saved Connection");
            app.replaceFixtureHost("gateway");
            app.answer(review, "Connect");
            app.answer(app.dialog("Open saved connection"), "OK");
            var result = app.dialog("Workspace Restore Result");
            assertThat(edt(() -> children(result).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .findFirst().orElseThrow().getText())).contains("control · profile changed during review");
            assertThat(connectorCalls.get()).isZero();
            assertThat(edt(() -> app.sessions().count())).isZero();
            app.answer(result, "OK");
        }
    }

    private static void respond(GuiWorkspaceFixture app, String choice, ActiveSessionNode previous) throws Exception {
        var review = app.dialog("Open Saved Connection");
        assertThat(edt(previous.view()::isShowing)).isTrue();
        app.answer(review, choice);
        await(() -> !review.isShowing());
    }
}
