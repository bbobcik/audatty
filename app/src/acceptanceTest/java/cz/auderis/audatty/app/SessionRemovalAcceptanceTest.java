package cz.auderis.audatty.app;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.SwingUtilities;
import javax.swing.JLabel;
import javax.swing.tree.TreePath;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.LoggerFactory;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.await;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.edt;
import static org.assertj.core.api.Assertions.assertThat;

class SessionRemovalAcceptanceTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void failedRetirementPreservesSiblingAndReportsOnlyForTheSelectedRow(boolean selectFailedRow) throws Exception {
        var release = new CountDownLatch(1);
        var connected = new AtomicInteger();
        var logger = (Logger) LoggerFactory.getLogger(MainWindowFactory.class);
        var messages = new ListAppender<ILoggingEvent>();
        messages.start();
        logger.addAppender(messages);
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> {
            boolean fail = connected.getAndIncrement() == 0;
            return new SshShellSession() {
                @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
                @Override public void write(byte[] bytes) { }
                @Override public void resize(TerminalSize newSize) { }
                @Override public void close() throws java.io.IOException {
                    if (!fail) return;
                    try { release.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new java.io.IOException(e); }
                    throw new java.io.IOException("fixture cleanup failure");
                }
            };
        })) {
            app.open("gateway");
            await(() -> app.sessions().count() == 1 && app.sessions().allMatch(s -> s.status().connectionState() == SshConnectionState.CONNECTED));
            var first = edt(() -> app.sessions().findFirst().orElseThrow());
            app.open("gateway");
            await(() -> app.sessions().count() == 2 && app.sessions().allMatch(s -> s.status().connectionState() == SshConnectionState.CONNECTED));
            var second = edt(() -> app.sessions().filter(s -> s != first).findFirst().orElseThrow());
            edt(() -> {
                app.factory.closeSession(first);
                if (selectFailedRow) app.factory.connectionTree.setSelectionPath(new TreePath(app.factory.findNode(first).getPath()));
            });
            release.countDown();
            await(first::retirementFailed);
            edt(() -> {
                assertThat(app.factory.findNode(first)).isNotNull();
                assertThat(first.stateLabel()).isEqualTo("CLOSE FAILED");
                assertThat(app.factory.findSessionById(first.id())).isEmpty();
                assertThat(app.factory.findSessionById(second.id())).containsSame(second);
                assertThat(second.view().isShowing()).isTrue();
                assertThat(app.factory.connectionTree.getLastSelectedPathComponent())
                        .isSameAs(app.factory.findNode(selectFailedRow ? first : second));
                var labels = GuiWorkspaceFixture.children(app.frame).filter(JLabel.class::isInstance).map(JLabel.class::cast).map(JLabel::getText).toList();
                if (selectFailedRow) assertThat(labels).contains("The session could not finish closing. Check the application log before exiting.");
                else assertThat(labels).doesNotContain("The session could not finish closing. Check the application log before exiting.");
                assertThat(messages.list).extracting(ILoggingEvent::getFormattedMessage)
                        .anyMatch(message -> message.contains("SESSION_CLEANUP_FAILED") && message.contains(first.id()));
            });
        } finally {
            release.countDown();
            logger.detachAppender(messages);
            messages.stop();
        }
    }

    @Test
    void shouldRetireAnAcceptedLiveSessionExactlyOnce() throws Exception {
        var closed = new ConcurrentLinkedQueue<String>();
        var release = new CountDownLatch(1);
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) ->
                session(parameters.host(), closed, release))) {
            app.open("gateway");
            app.open("staging");
            await(() -> app.sessions().count() == 2
                    && app.sessions().allMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var gateway = edt(() -> app.sessions().filter(node -> node.title().equals("Gateway")).findFirst().orElseThrow());
            edt(() -> app.factory.connectionTree.setSelectionPath(new TreePath(app.factory.findNode(gateway).getPath())));
            app.clickLater("Close Session…");
            var prompt = app.dialog("Close Session");
            assertThat(edt(() -> prompt.getRootPane().getDefaultButton().getText())).isEqualTo("Cancel");
            app.answer(prompt, "Close Session");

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
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            byte[] before = Files.readAllBytes(app.settingsFile);
            var profile = edt(() -> app.profile("gateway"));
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

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRetireOnlyTheSessionsOfASuccessfullyRemovedProfile(boolean writeFails) throws Exception {
        var closed = new ConcurrentLinkedQueue<String>();
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) ->
                session(parameters.host(), closed, new CountDownLatch(0)))) {
            app.open("gateway");
            app.open("gateway");
            app.open("staging");
            await(() -> app.sessions().count() == 3 && app.sessions().allMatch(node ->
                    node.status().connectionState() == SshConnectionState.CONNECTED));
            var profile = edt(() -> app.profile("gateway"));
            var path = app.settingsFile;
            if (writeFails) Files.writeString(path, "{");
            app.select(profile);
            app.clickLater("Remove Profile…");
            app.answer(app.dialog("Remove Profile"), "Remove Profile");

            if (writeFails) {
                var failure = app.dialog("Save configuration");
                app.answer(failure, "OK");
                await(() -> !failure.isShowing());
                assertThat(edt(() -> app.factory.findNode(profile))).isNotNull();
                assertThat(edt(() -> app.sessions().count())).isEqualTo(3);
                assertThat(closed).isEmpty();
                assertThat(Files.readString(path)).isEqualTo("{");
            } else {
                await(() -> app.factory.findNode(profile) == null && app.sessions().count() == 1);
                assertThat(closed).containsExactly("gateway.example.test", "gateway.example.test");
                assertThat(edt(() -> app.sessions().findFirst().orElseThrow().title())).isEqualTo("Staging");
                assertThat(Files.readString(path)).doesNotContain("gateway.example.test");
            }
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
