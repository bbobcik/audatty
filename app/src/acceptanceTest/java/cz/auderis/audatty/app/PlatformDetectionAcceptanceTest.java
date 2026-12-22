package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.probe.SshProbeDefinition;
import cz.auderis.audatty.ssh.probe.SshProbeExecutor;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class PlatformDetectionAcceptanceTest {
    @TempDir Path home;

    private enum Run { APPLY, CANCEL_REVIEW, PROFILE_CHANGED, UNSUPPORTED, UNREACHABLE, CANCEL_PROBE }

    @ParameterizedTest
    @EnumSource(Run.class)
    void shouldSaveThePlatformOnlyAfterApproval(Run run) throws Exception {
        var started = new CountDownLatch(1);
        var interrupted = new CountDownLatch(1);
        SshProbeExecutor probes = new SshProbeExecutor() {
            @Override public SshProbeResult execute(SshConnectionParameters parameters, SshProbeDefinition definition)
                    throws java.io.IOException {
                assertThat(definition.command()).isEqualTo("cat /etc/os-release");
                started.countDown();
                if (run == Run.CANCEL_PROBE) {
                    try {
                        new CountDownLatch(1).await();
                    } catch (InterruptedException cancelled) {
                        // The real executor leaves the thread interrupted.
                        Thread.currentThread().interrupt();
                        interrupted.countDown();
                        throw new InterruptedIOException();
                    }
                }
                if (run == Run.UNREACHABLE) throw new java.net.ConnectException("refused");
                String release = run == Run.UNSUPPORTED ? "linuxmint 22" : "debian 12";
                return SshProbeResult.completed(definition, 0, Duration.ofMillis(1), release.length(), 0,
                        Map.of("release", release));
            }
        };
        try (var app = GuiWorkspaceFixture.probing(home, (parameters, size, listener) -> {
            throw new java.io.IOException("No shell is opened");
        }, probes)) {
            var before = Files.readString(app.settingsFile);
            app.select(edt(() -> app.profile("gateway")));
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Detect Platform…").doClick(0));
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

            switch (run) {
                case CANCEL_PROBE -> {
                    var running = app.dialog("Detect Platform");
                    app.answer(running, "Cancel");
                    assertThat(interrupted.await(5, TimeUnit.SECONDS)).isTrue();
                    await(() -> !running.isShowing());
                }
                case UNSUPPORTED, UNREACHABLE -> {
                    var manual = offering(app, "Manage Tags…");
                    assertThat(edt(() -> labels(manual))).contains(run == Run.UNSUPPORTED
                            ? new String[]{"linuxmint 22", "not supported"}
                            : new String[]{"The connection could not be opened", "could not be detected"});
                    app.answer(manual, "Close");
                    await(() -> !manual.isShowing());
                }
                default -> {
                    var review = offering(app, "Apply Platform");
                    assertThat(edt(() -> labels(review))).contains("Gateway", "Current platform: none",
                            "Detected: Debian 12", "Create the tag “Debian 12”");
                    if (run == Run.PROFILE_CHANGED) app.replaceFixtureHost("gateway");
                    app.answer(review, run == Run.CANCEL_REVIEW ? "Cancel" : "Apply Platform");
                    await(() -> !review.isShowing());
                }
            }

            if (run == Run.APPLY) {
                await(() -> read(app.settingsFile).contains("\"Debian 12\""));
                assertThat(Files.readString(app.settingsFile)).containsPattern("\"id\"\\s*:\\s*\"debian\"")
                        .containsPattern("\"profileId\"\\s*:\\s*\"gateway\"");
            } else {
                if (run == Run.PROFILE_CHANGED) {
                    var problem = app.dialog("Detect platform");
                    app.answer(problem, "OK");
                    await(() -> !problem.isShowing());
                }
                assertThat(Files.readString(app.settingsFile)).isEqualTo(before);
            }
        }
    }

    private static JDialog offering(GuiWorkspaceFixture app, String button) throws InterruptedException {
        await(() -> find(app, button) != null);
        return edt(() -> find(app, button));
    }

    private static JDialog find(GuiWorkspaceFixture app, String button) {
        return Arrays.stream(app.frame.getOwnedWindows()).filter(JDialog.class::isInstance).map(JDialog.class::cast)
                .filter(dialog -> dialog.isShowing() && buttons(dialog).anyMatch(item -> button.equals(item.getText())))
                .findFirst().orElse(null);
    }

    private static String labels(JDialog dialog) {
        return children(dialog).filter(JLabel.class::isInstance).map(JLabel.class::cast).map(JLabel::getText)
                .filter(java.util.Objects::nonNull).collect(Collectors.joining("\n"));
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (java.io.IOException unreadable) {
            return "";
        }
    }
}
