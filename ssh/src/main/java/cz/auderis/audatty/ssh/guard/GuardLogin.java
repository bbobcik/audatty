package cz.auderis.audatty.ssh.guard;

import cz.auderis.audatty.ssh.ApacheMinaSshConnectionSetup;
import cz.auderis.audatty.ssh.SshClientFactory;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import com.google.inject.Inject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.channel.ChannelExec;

/**
 * Asks a server about a safety net through a new SSH login.
 * Every call signs in again, because an existing connection proves nothing about new ones.
 * The login accepts only the host key that the session has verified, on any port.
 */
@Slf4j
public final class GuardLogin {
    public enum Action { READ, KEEP, RESTORE }

    private static final String BASE = "/var/lib/audatty-guard";
    private static final Pattern ID = Pattern.compile("[0-9a-f]{32}");
    /** Longer than the longest wait inside the commands. */
    private static final Duration TIMEOUT = Duration.ofSeconds(45);

    private final ApacheMinaSshConnectionSetup connections;

    @Inject
    public GuardLogin(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy) {
        this.connections = new ApacheMinaSshConnectionSetup(clientFactory, hostKeyPolicy);
    }

    /**
     * @param fingerprint the verified host key of the session
     * @param permitted   false when the operator cancelled or the session is no longer the reviewed one
     * @return what the server says after the action
     * @throws IOException when the login itself fails, so that nothing was asked
     */
    public GuardState run(SshConnectionParameters parameters, String fingerprint, String id, Action action,
                          BooleanSupplier permitted) throws IOException {
        var answer = ask(parameters, fingerprint, command(id, action), permitted);
        var state = answer.<GuardState>map(output -> GuardState.parse(id, output)).orElseGet(GuardState.Unknown::new);
        log.info("Safety net login id={} action={} state={}", id, action, state.getClass().getSimpleName());
        return state;
    }

    /** Finds the safety net of the server when its ID is not known. */
    public Optional<String> activeId(SshConnectionParameters parameters, String fingerprint, BooleanSupplier permitted)
            throws IOException {
        var answer = ask(parameters, fingerprint, "sh -c 'cat " + BASE + "/active 2>/dev/null || true'", permitted);
        return answer.map(output -> new String(output, StandardCharsets.US_ASCII))
                .filter(text -> text.length() == 33 && text.endsWith("\n")).map(String::strip)
                .filter(text -> ID.matcher(text).matches());
    }

    /**
     * The command for the login shell of the account, which may be Bash, Zsh or fish.
     * The claim is an atomic rename, so it wins completely or has no effect.
     */
    static String command(String id, Action action) {
        if (!ID.matcher(id).matches()) throw new IllegalArgumentException("A safety net ID has 32 hexadecimal digits");
        var script = new StringBuilder("d=").append(BASE).append('/').append(id).append("; echo ").append(id)
                .append("; [ -d $d ] || { echo none; exit 0; }; ");
        if (action == Action.KEEP) {
            script.append("if mv -T $d/link/pending $d/link/kept 2>/dev/null; then ")
                    .append("for i in 1 2 3 4 5; do grep -q \";armed;\" $d/status || break; sleep 1; done; fi; ");
        } else if (action == Action.RESTORE) {
            script.append("if mv -T $d/link/pending $d/link/restore 2>/dev/null; then ")
                    .append("for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20 21 22 23 24 25; do ")
                    .append("grep -qE \";(armed|restoring);\" $d/status || break; sleep 1; done; fi; ");
        }
        script.append("cat $d/status; cat /proc/sys/kernel/random/boot_id; cut -d. -f1 /proc/uptime");
        return "sh -c '" + script + "'";
    }

    /** @return the output of the command, or empty when it was sent and no complete answer came back */
    private Optional<byte[]> ask(SshConnectionParameters parameters, String fingerprint, String command,
                                 BooleanSupplier permitted) throws IOException {
        Objects.requireNonNull(fingerprint);
        try (var lease = connections.openSessionKeyProbe(parameters, command, fingerprint, permitted)) {
            try {
                return exchange(lease.channel());
            } catch (InterruptedIOException cancelled) {
                throw cancelled;
            } catch (IOException lost) {
                log.warn("Safety net command got no answer type={}", lost.getClass().getSimpleName());
                return Optional.empty();
            }
        }
    }

    private static Optional<byte[]> exchange(ChannelExec channel) throws IOException {
        var output = new Bounded();
        channel.setOut(output);
        channel.setErr(OutputStream.nullOutputStream());
        channel.open().verify(TIMEOUT);
        var closed = new CompletableFuture<Void>();
        channel.addCloseFutureListener(_ -> closed.complete(null));
        try {
            closed.get(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException timeout) {
            return Optional.empty();
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("The safety net login was cancelled");
        } catch (ExecutionException failure) {
            return Optional.empty();
        }
        Integer exit = channel.getExitStatus();
        return exit == null || exit != 0 ? Optional.empty() : Optional.of(output.bytes());
    }

    /** Keeps one byte more than the limit, so that too much output is recognized. */
    private static final class Bounded extends OutputStream {
        private final ByteArrayOutputStream kept = new ByteArrayOutputStream();

        @Override
        public synchronized void write(int value) {
            if (kept.size() <= GuardState.LIMIT) kept.write(value);
        }

        @Override
        public synchronized void write(byte[] buffer, int offset, int length) {
            kept.write(buffer, offset, Math.min(length, GuardState.LIMIT + 1 - kept.size()));
        }

        synchronized byte[] bytes() {
            return kept.toByteArray();
        }
    }
}
