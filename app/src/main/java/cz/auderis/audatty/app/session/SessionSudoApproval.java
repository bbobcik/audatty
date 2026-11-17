package cz.auderis.audatty.app.session;

import cz.auderis.audatty.ssh.SshConnectionBinding;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshSudoCompanion;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Owns approval for one live session attempt and disposes it on retirement. */
public final class SessionSudoApproval implements AutoCloseable {
    private final SshConnectionBinding binding;
    private final BooleanSupplier live;
    private final Runnable changed;
    private final Consumer<String> diagnostic;
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile SshSudoCompanion companion;
    private volatile SshSudoCompanion.Request request;

    SessionSudoApproval(SshConnectionBinding binding, BooleanSupplier live, Runnable changed, Consumer<String> diagnostic) {
        this.binding = binding;
        this.live = live;
        this.changed = changed;
        this.diagnostic = diagnostic;
    }

    public SshConnectionBinding binding() { return binding; }
    public boolean available() { return !closed.get() && live.getAsBoolean(); }

    public Optional<SshSudoCompanion.Request> pendingRequest() {
        var current = request;
        return current != null && current(current) ? Optional.of(current) : Optional.empty();
    }

    public boolean current(SshSudoCompanion.Request candidate) {
        var channel = companion;
        return available() && channel != null && channel.isPending(candidate);
    }

    void start(SshShellSession shell, SshSudoCompanion.Activation activation, Runnable ready) {
        Thread.startVirtualThread(() -> {
            try (var opened = shell.openSudoCompanion(activation)) {
                companion = opened;
                if (!available()) return;
                SwingUtilities.invokeLater(() -> {
                    if (available()) ready.run();
                });
                while (available()) {
                    var next = opened.nextRequest(() -> SwingUtilities.invokeLater(changed));
                    request = next;
                    SwingUtilities.invokeLater(changed);
                    if (next == null) break;
                }
                if (available()) report("SUDO_CHANNEL_CLOSED");
            } catch (IOException failure) {
                if (available()) report("SUDO_CHANNEL_UNAVAILABLE");
            } finally {
                closed.set(true);
                request = null;
                companion = null;
                SwingUtilities.invokeLater(changed);
            }
        });
    }

    public void resolve(SshSudoCompanion.Request candidate, char[] value) {
        Thread.startVirtualThread(() -> {
            try {
                var channel = companion;
                if (!current(candidate) || channel == null) {
                    report("SUDO_REQUEST_EXPIRED");
                    return;
                }
                boolean sent = value == null ? channel.cancel(candidate) : channel.approve(candidate, value);
                if (!sent && value != null) {
                    if (channel.isPending(candidate)) channel.cancel(candidate);
                    report("SUDO_RESPONSE_REJECTED");
                }
            } catch (IOException failure) {
                report("SUDO_DELIVERY_UNCERTAIN");
            } finally {
                if (value != null) Arrays.fill(value, '\0');
                SwingUtilities.invokeLater(changed);
            }
        });
    }

    private void report(String code) {
        SwingUtilities.invokeLater(() -> {
            if (live.getAsBoolean()) diagnostic.accept(code);
        });
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            var channel = companion;
            if (channel != null) channel.close();
        }
    }
}
