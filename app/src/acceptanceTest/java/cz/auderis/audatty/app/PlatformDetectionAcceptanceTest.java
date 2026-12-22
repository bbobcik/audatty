package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.probe.SshProbeDefinition;
import cz.auderis.audatty.ssh.probe.SshProbeExecutor;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.swing.JDialog;
import javax.swing.SwingUtilities;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class PlatformDetectionAcceptanceTest {
    @TempDir Path home;

    /** Each run states the reasons and recovery texts that it logs, and the operator sees the same recovery texts. */
    private enum Run {
        APPLY, CANCEL_REVIEW, CANCEL_PROBE,
        PROFILE_CHANGED("PLATFORM_TARGET_CHANGED",
                "The connection or its tags changed, so nothing was saved. Run the detection again."),
        UNSUPPORTED("PLATFORM_NOT_SUPPORTED",
                "This distribution is not supported. Choose the closest platform by hand, or set the variables yourself."),
        UNREACHABLE("ConnectException",
                "The connection could not be opened. Check the configured port, the service, and network or VPN access, then retry.",
                "PLATFORM_DETECTION_FAILED",
                "The platform could not be detected. Check that the profile can connect, or choose the platform by hand.");

        private final List<String> logged = new ArrayList<>();
        private final List<String> recoveries = new ArrayList<>();

        Run(String... reasonsAndRecoveries) {
            for (int i = 0; i < reasonsAndRecoveries.length; i += 2) {
                recoveries.add(reasonsAndRecoveries[i + 1]);
                logged.add("Detect platform failed reason=" + reasonsAndRecoveries[i] + ". " + reasonsAndRecoveries[i + 1]);
            }
        }
    }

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
        try (var log = new CapturedLog(); var app = GuiWorkspaceFixture.probing(home, (parameters, size, listener) -> {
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
                    assertThat(edt(() -> labelText(manual))).contains(run.recoveries);
                    if (run == Run.UNSUPPORTED) assertThat(edt(() -> labelText(manual))).contains("linuxmint 22");
                    app.answer(manual, "Close");
                    await(() -> !manual.isShowing());
                }
                default -> {
                    var review = offering(app, "Apply Platform");
                    assertThat(edt(() -> labelText(review))).contains("Gateway", "Current platform: none",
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
                    assertThat(edt(() -> labelText(problem))).contains(run.recoveries);
                    app.answer(problem, "OK");
                    await(() -> !problem.isShowing());
                }
                assertThat(Files.readString(app.settingsFile)).isEqualTo(before);
            }
            assertThat(log.failures("Detect platform")).isEqualTo(run.logged);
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

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (java.io.IOException unreadable) {
            return "";
        }
    }
}
