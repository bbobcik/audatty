package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;

import cz.auderis.audatty.app.workspace.WorkspaceArrangement;
import cz.auderis.audatty.app.workspace.WorkspaceProfile;
import cz.auderis.audatty.app.workspace.WorkspaceProfiles;
import cz.auderis.audatty.app.workspace.WorkspaceProfileMigration;
import cz.auderis.audatty.app.workspace.WorkspaceLayout;

import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.audatty.settings.WindowPlacement;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import cz.auderis.audatty.app.gui.shell.DisplaySetup;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JTextArea;
import javax.swing.JDialog;
import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class WorkspaceLayoutRestoreAcceptanceTest {
    @TempDir Path home;

    @Test
    void defersDockingConnectedWorkspaceSlotUntilOwnedDialogCloses() throws Exception {
        var first = DisplaySetup.current().orElseThrow();
        var second = new DisplaySetup(List.of(new DisplaySetup.Screen(123456, 0, 1234, 900, 1234, 900, 1, 1, true)));
        if (second.equals(first)) {
            second = new DisplaySetup(List.of(new DisplaySetup.Screen(123457, 0, 1234, 900, 1234, 900, 1, 1, true)));
        }
        var sample = new AtomicReference<>(first);
        var samples = new AtomicInteger();
        var calls = new AtomicInteger();
        var closes = new AtomicInteger();
        var transport = new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) {}
            @Override public void resize(TerminalSize size) {}
            @Override public void close() { closes.incrementAndGet(); }
        };
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            calls.incrementAndGet();
            return transport;
        }, () -> { samples.incrementAndGet(); return sample.get(); })) {
            var slot = UUID.fromString("a0000000-0000-0000-0000-000000000001");
            var shell = new WorkspaceArrangement.Shell(null, null, UiLayoutSettings.ChromeVisibility.defaults(), null, 280);
            var detached = new WorkspaceArrangement(shell, null, Map.of(slot, new WorkspaceArrangement.SlotPlacement(
                    new WindowPlacement("unavailable", 30, 45, 700, 420, false))));
            var docked = new WorkspaceArrangement(shell, slot, Map.of(slot, new WorkspaceArrangement.SlotPlacement(null)));
            var profile = new WorkspaceProfile(UUID.fromString("a0000000-0000-0000-0000-000000000002"), "Operations", List.of(
                    new WorkspaceProfile.Slot(slot, "control", "server:internal:gateway")),
                    List.of(new WorkspaceProfile.Variant(first, detached), new WorkspaceProfile.Variant(second, docked)), detached);
            SwingUtilities.invokeLater(() -> app.factory.openWorkspace(app.frame, profile, false));
            app.answer(app.dialog("Restore Workspace Profile"), "Review Connections");
            app.answer(app.dialog("Open Saved Connection"), "Connect");
            app.answer(app.dialog("Workspace Restore Result"), "OK");
            await(() -> app.sessions().anyMatch(n -> n.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            var coordinator = session.coordinator();
            var window = edt(() -> app.factory.windowFor(session));
            assertThat(window).isNotSameAs(app.frame);
            var dialog = edt(() -> {
                var owned = new JDialog(window);
                owned.setSize(200, 100);
                owned.setVisible(true);
                return owned;
            });
            sample.set(second);
            // Two monitor samples accept the new setup; further samples must still defer docking.
            int priorSamples = samples.get();
            await(() -> samples.get() >= priorSamples + 4);
            assertThat(edt(() -> app.factory.windowFor(session))).isSameAs(window);
            assertThat(edt(dialog::isShowing)).isTrue();
            edt(dialog::dispose);
            await(() -> app.factory.windowFor(session) == app.frame);
            assertThat(edt(() -> SwingUtilities.getWindowAncestor(session.view()))).isSameAs(app.frame);
            assertThat(edt(() -> app.sessions().findFirst().orElseThrow())).isSameAs(session);
            assertThat(session.coordinator()).isSameAs(coordinator);
            assertThat(session.status().connectionState()).isEqualTo(SshConnectionState.CONNECTED);
            assertThat(calls).hasValue(1);
            assertThat(closes).hasValue(0);
        }
    }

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
            await(() -> app.sessions().anyMatch(n -> n.status().connectionState() == SshConnectionState.CONNECTED));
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
            await(() -> logs.status().connectionState() == SshConnectionState.CONNECTED);
            assertThat(edt(() -> app.factory.windowFor(logs))).isNotSameAs(app.frame);
            assertThat(edt(previous.view()::isShowing)).isTrue();
            assertThat(edt(() -> app.sessions().filter(n -> n == previous).count())).isEqualTo(1);
            assertThat(previous.status().connectionState()).isEqualTo(SshConnectionState.CONNECTED);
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

    @Test
    void rejectsChangedEffectiveSettingsBeforeConnectorDispatch() throws Exception {
        var connectorCalls = new AtomicInteger();
        var logger = (Logger) LoggerFactory.getLogger(MainWindowFactory.class);
        var captured = new ListAppender<ILoggingEvent>();
        captured.start();
        logger.addAppender(captured);
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            connectorCalls.incrementAndGet();
            throw new AssertionError("Changed inherited settings must not dispatch");
        })) {
            var layout = new WorkspaceLayout(List.of(new WorkspaceLayout.Slot("control", "server:internal:gateway", null)),
                    "control", null, null, UiLayoutSettings.ChromeVisibility.defaults(), null, 280);
            SwingUtilities.invokeLater(() -> app.factory.openWorkspace(app.frame,
                    WorkspaceProfileMigration.fromLayout("Operations", layout), false));
            app.answer(app.dialog("Restore Workspace Profile"), "Review Connections");
            var review = app.dialog("Open Saved Connection");
            edt(() -> {
                var row = app.factory.findNode(app.profile("gateway"));
                var group = (GroupNode) ((javax.swing.tree.DefaultMutableTreeNode) row.getParent()).getUserObject();
                group.terminalPreferences(new InheritableTerminalPreferences(null, null, null, null, 1234, null, null, null, null, null));
            });
            app.answer(review, "Connect");
            var warning = app.dialog("Open saved connection");
            assertThat(edt(() -> children(warning).filter(javax.swing.JLabel.class::isInstance)
                    .map(javax.swing.JLabel.class::cast).map(javax.swing.JLabel::getText)
                    .filter(java.util.Objects::nonNull).collect(java.util.stream.Collectors.joining(" "))))
                    .contains("The profile changed during review. Select the current profile and review its destination again.");
            app.answer(warning, "OK");
            var result = app.dialog("Workspace Restore Result");
            assertThat(edt(() -> children(result).filter(JTextArea.class::isInstance).map(JTextArea.class::cast)
                    .findFirst().orElseThrow().getText())).contains("control · profile changed during review");
            assertThat(captured.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
                    .contains("PROFILE_CHANGED_DURING_REVIEW", "The profile changed during review. Select the current profile and review its destination again."));
            assertThat(connectorCalls.get()).isZero();
            assertThat(edt(() -> app.sessions().count())).isZero();
            app.answer(result, "OK");
        } finally {
            logger.detachAppender(captured);
            captured.stop();
        }
    }

    private static void respond(GuiWorkspaceFixture app, String choice, ActiveSessionNode previous) throws Exception {
        var review = app.dialog("Open Saved Connection");
        assertThat(edt(previous.view()::isShowing)).isTrue();
        app.answer(review, choice);
        await(() -> !review.isShowing());
    }
}
