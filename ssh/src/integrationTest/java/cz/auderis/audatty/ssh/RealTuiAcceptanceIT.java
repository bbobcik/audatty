package cz.auderis.audatty.ssh;

import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;

import cz.auderis.audatty.ssh.hostkey.FileKnownHostsStore;
import cz.auderis.audatty.ssh.hostkey.HostKeyDecision;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.audatty.terminal.swing.TerminalInputSource;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.swing.SwingUtilities;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Exercises real full-screen applications as ordinary SSH terminal traffic. */
@Testcontainers
final class RealTuiAcceptanceIT {
    @Container
    private static final GenericContainer<?> SSH = new GenericContainer<>(ApacheMinaSshShellSessionConnectorIT.sshServerImage())
            .withExposedPorts(22)
            .waitingFor(Wait.forListeningPort().withStartupTimeout(Duration.ofSeconds(60)));

    @TempDir
    private Path tempDir;

    @ParameterizedTest(name = "{0}")
    @CsvSource(textBlock = """
            vim,  'vim -u NONE -n /tmp/audatty-fixture', 'synthetic-content'
            less, 'less /tmp/audatty-fixture',             'synthetic-content'
            htop, 'htop -d 50',                           'CPU'
            tmux, 'tmux -L audatty new -s synthetic',     'synthetic'
            """)
    void shouldDisplayResizeAndExitRealApplication(String name, String command, String expected) throws Exception {
        TerminalSize initial = new TerminalSize(80, 24);
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(initial, 100));
        Object changed = new Object();
        AtomicReference<String> failure = new AtomicReference<>();
        var clients = new SshClientFactory() {
            @Override
            protected HostConfigEntryResolver hostConfigResolver() {
                return HostConfigEntryResolver.EMPTY;
            }
        };
        var connector = new ApacheMinaSshShellSessionConnector(clients,
                new HostKeyPolicy(new FileKnownHostsStore(tempDir.resolve("known_hosts")), identity -> HostKeyDecision.TRUST_AND_STORE));
        var parameters = new SshConnectionParameters(SSH.getHost(), SSH.getMappedPort(22), "audatty_bash",
                new SshAuthentication.Password("secret".toCharArray()));
        try (SshShellSession session = connector.connect(parameters, initial, event -> {
            if (event.type() == SshShellSessionEventType.OUTPUT) {
                try {
                    SwingUtilities.invokeAndWait(() -> panel.acceptOutput(event.bytes()));
                } catch (Exception exception) {
                    failure.set(exception.toString());
                }
            } else if (event.type() == SshShellSessionEventType.FAILURE) {
                failure.set(event.message());
            }
            synchronized (changed) { changed.notifyAll(); }
        })) {
            panel.addInputListener(new cz.auderis.audatty.terminal.swing.TerminalInputListener() {
                @Override public void onInput(byte[] bytes) { }
                @Override public void onInput(TerminalInputSource source, byte[] bytes) {
                    if (source == TerminalInputSource.TERMINAL_REPLY) {
                        try { session.write(bytes); } catch (Exception exception) { failure.set(exception.toString()); }
                    }
                }
            });
            send(session, "stty -echo; export TERM=xterm-256color; printf 'synthetic-content\\n' > /tmp/audatty-fixture; printf 'AUDATTY_%s\\n' READY\n");
            awaitText(panel, changed, failure, "AUDATTY_READY");
            send(session, command + "; printf 'AUDATTY_%s\\n' RECOVERED\n");
            awaitText(panel, changed, failure, expected);
            TerminalSize resized = new TerminalSize(90, 30);
            SwingUtilities.invokeAndWait(() -> {
                panel.screen().resize(resized);
                panel.acceptOutput("\u001b[2J\u001b[H".getBytes(StandardCharsets.UTF_8));
            });
            session.resize(resized);
            awaitText(panel, changed, failure, expected);
            send(session, switch (name) { case "vim" -> ":qa!\n"; case "tmux" -> "\u0002d"; default -> "q"; });
            awaitText(panel, changed, failure, "AUDATTY_RECOVERED");
            SwingUtilities.invokeAndWait(() -> assertThat(panel.alternateScreen()).as(name + " restored the main screen").isFalse());
        }
    }

    private static void send(SshShellSession session, String value) throws Exception {
        session.write(value.getBytes(StandardCharsets.UTF_8));
    }

    private static void awaitText(TerminalPanel panel, Object changed, AtomicReference<String> failure, String expected) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        synchronized (changed) {
            while (true) {
                AtomicReference<String> text = new AtomicReference<>();
                SwingUtilities.invokeAndWait(() -> text.set(panel.visibleText()));
                assertThat(failure.get()).isNull();
                if (text.get().contains(expected)) return;
                long remaining = deadline - System.nanoTime();
                assertThat(remaining).as("waiting for synthetic screen text %s; screen: %s", expected, text.get()).isPositive();
                java.util.concurrent.TimeUnit.NANOSECONDS.timedWait(changed, remaining);
            }
        }
    }
}
