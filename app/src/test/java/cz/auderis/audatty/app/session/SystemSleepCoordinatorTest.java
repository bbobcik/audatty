package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.settings.SystemPreferences.WakePolicy;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SshShellSessionListener;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SystemSleepCoordinatorTest {
    @ParameterizedTest
    @CsvSource({
            "REMAIN_DISCONNECTED, 1, true, false, false",
            "IF_IP_UNCHANGED, 1, true, true, false",
            "IF_IP_UNCHANGED, 2, true, false, false",
            "IF_IP_UNCHANGED, 0, true, false, false",
            "ALWAYS, 2, true, true, false",
            "ALWAYS, 0, true, true, true",
            "ALWAYS, 1, false, false, false"
    })
    void drainsBeforeWakeAndAttemptsOnlyNonInteractiveReconnects(WakePolicy policy, int addressAfter,
                                                                boolean keyLogin, boolean resumes, boolean failResume)
            throws Exception {
        var addresses = new AtomicReference<>(address(1));
        var reconnectCalls = new AtomicInteger();
        var closes = new AtomicInteger();
        var vaultLocked = new AtomicBoolean();
        var states = new LinkedBlockingQueue<TerminalSessionStatus>();
        var diagnostics = new LinkedBlockingQueue<UserDiagnostic>();
        var connector = new SshShellSessionConnector() {
            @Override public SshShellSession connect(SshConnectionParameters parameters, TerminalSize size,
                                                     SshShellSessionListener listener) {
                return handle(closes);
            }

            @Override public SshShellSession connectWithoutPrompts(SshConnectionParameters parameters, TerminalSize size,
                                                                  SshShellSessionListener listener) throws IOException {
                assertThat(closes.get()).isEqualTo(1);
                assertThat(parameters.authentication()).isInstanceOfSatisfying(SshAuthentication.PublicKeyFile.class,
                        key -> assertThat(key.passphrasePrompt()).isNull());
                reconnectCalls.incrementAndGet();
                if (failResume) throw new UnknownHostException();
                return handle(closes);
            }
        };
        var panel = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 24), 100));
        try (var session = new TerminalSessionCoordinator(panel, connector)) {
            session.setStatusConsumer(states::add);
            session.setDiagnosticConsumer(diagnostics::add);
            var systemSleep = new SystemSleepCoordinator(() -> policy, () -> List.of(session),
                    addresses::get, () -> true, () -> vaultLocked.set(true));
            SshAuthentication authentication = keyLogin
                    ? new SshAuthentication.PublicKeyFile(Path.of("fixture-key"))
                    : new SshAuthentication.KeyboardInteractive((_, _) -> null);
            session.connect(new SshConnectionParameters("fixture.invalid", 22, "tester", authentication));
            awaitState(states, SshConnectionState.CONNECTED);
            SwingUtilities.invokeAndWait(systemSleep::suspend);
            assertThat(vaultLocked).isTrue();
            assertThat(session.captureInputTarget().getAsBoolean()).isFalse();
            awaitState(states, SshConnectionState.DISCONNECTED);
            assertThat(closes).hasValue(1);
            addresses.set(address(addressAfter));
            SwingUtilities.invokeAndWait(systemSleep::finishWake);

            if (resumes) {
                awaitState(states, failResume ? SshConnectionState.FAILED : SshConnectionState.CONNECTED);
                assertThat(reconnectCalls).hasValue(1);
            } else {
                assertThat(reconnectCalls).hasValue(0);
                assertThat(session.captureInputTarget().getAsBoolean()).isFalse();
            }
            assertThat(diagnostics).isEmpty();
        }
    }

    private static Set<InetAddress> address(int number) throws UnknownHostException {
        return number == 0 ? Set.of() : Set.of(InetAddress.getByAddress(new byte[]{(byte) 192, 0, 2, (byte) number}));
    }

    private static SshShellSession handle(AtomicInteger closes) {
        return new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) {}
            @Override public void resize(TerminalSize size) {}
            @Override public void close() { closes.incrementAndGet(); }
        };
    }

    private static void awaitState(LinkedBlockingQueue<TerminalSessionStatus> states, SshConnectionState target)
            throws InterruptedException {
        for (int statusCount = 0; statusCount < 6; statusCount++) {
            var status = states.poll(5, TimeUnit.SECONDS);
            assertThat(status).as("session status while expecting %s", target).isNotNull();
            if (status.connectionState() == target) return;
        }
        throw new AssertionError("Session did not reach " + target);
    }
}
