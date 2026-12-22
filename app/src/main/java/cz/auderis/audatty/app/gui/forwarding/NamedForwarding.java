package cz.auderis.audatty.app.gui.forwarding;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.ssh.ApacheMinaSshConnectionSetup;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshForwardingRegistry;
import cz.auderis.audatty.ssh.SshPortForwardingRule;
import lombok.extern.slf4j.Slf4j;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;

/** Independently owned forwarding connections, keyed by the saved profile and reviewed rule. */
@Slf4j
public final class NamedForwarding {
    enum State { STARTING, READY, DISABLED, STOPPING, FAILED }

    record Key(String profile, SshPortForwardingRule rule) {
        /** Text shown to the user; the profile key is identity only and never displayed. */
        String label(String profileName) {
            return profileName + " • " + rule.name() + " (" + rule.kind() + " " + rule.bindHost() + ":" + rule.bindPort() + ")";
        }
    }
    record Status(Key key, String profileName, State state, String reason, java.util.UUID attempt) {
        String label() {
            return key.label(profileName);
        }
    }

    private static final int MAX_TUNNELS = 24;
    private final LinkedHashMap<Key, Running> entries = new LinkedHashMap<>();
    private final ApacheMinaSshConnectionSetup ssh;
    private final SshForwardingRegistry forwarding;
    private boolean closed;

    @com.google.inject.Inject
    NamedForwarding(cz.auderis.audatty.ssh.SshClientFactory factory, cz.auderis.audatty.ssh.hostkey.HostKeyPolicy trust,
                    SshForwardingRegistry forwarding) {
        ssh = new ApacheMinaSshConnectionSetup(factory, trust);
        this.forwarding = forwarding;
    }

    private static final class Running {
        final String profileName;
        final Object gate = new Object();
        final CompletableFuture<Void> stopped = new CompletableFuture<>();
        final java.util.UUID attempt = java.util.UUID.randomUUID();
        volatile State state = State.STARTING;
        volatile ApacheMinaSshConnectionSetup.ChannelLease<AutoCloseable> lease;
        String reason = "";
        Thread worker;
        boolean stop;

        Running(String profileName) {
            this.profileName = profileName;
        }

        void requestStop() {
            synchronized (gate) {
                stop = true;
                if (worker != null && state == State.STARTING) {
                    worker.interrupt();
                }
                gate.notifyAll();
            }
        }
    }

    boolean start(Key key, String profileName, SshConnectionParameters parameters, BooleanSupplier current) {
        Running existing = entries.get(key);
        if (closed || (existing != null && existing.state != State.FAILED) || !current.getAsBoolean()) {
            return false;
        }
        entries.values().removeIf(value -> value.state == State.FAILED);
        if (entries.size() >= MAX_TUNNELS) {
            return false;
        }
        Running task = new Running(profileName);
        entries.put(key, task);
        task.worker = Thread.ofVirtual().unstarted(() -> run(key, parameters, task));
        task.worker.start();
        return true;
    }

    @SuppressWarnings("try")
    private void run(Key key, SshConnectionParameters parameters, Running task) {
        String reason = "";
        try (var lease = ssh.openForwarding(parameters, key.rule(), forwarding)) {
            task.lease = lease;
            SwingUtilities.invokeLater(() -> {
                if (entries.get(key) == task && task.state == State.STARTING) {
                    task.state = State.READY;
                }
            });
            synchronized (task.gate) {
                while (!task.stop && lease.isOpen()) {
                    task.gate.wait(1_000);
                }
                if (!task.stop) {
                    reason = OperationDiagnostics.report(log, "Run named tunnel", "CONNECTION_CLOSED",
                            "The SSH connection closed. Reconnect the network or VPN if needed, then review and start the tunnel again.");
                }
            }
        } catch (InterruptedException failure) {
            Thread.interrupted();
        } catch (IOException | RuntimeException failure) {
            if (failure instanceof java.net.BindException || failure.getCause() instanceof java.net.BindException) {
                reason = OperationDiagnostics.report(log, "Start named tunnel", "PORT_IN_USE",
                        "The requested port is already in use. Stop the other tunnel or change the bind port in the profile.");
            } else {
                reason = OperationDiagnostics.forFailure(log, "Run named tunnel", failure,
                        "The tunnel could not be started or closed. Check the profile connection and forwarding rule before retrying.");
            }
        } finally {
            task.lease = null;
            String outcome = reason;
            SwingUtilities.invokeLater(() -> {
                if (entries.get(key) == task) {
                    if (outcome.isEmpty()) {
                        entries.remove(key);
                    } else {
                        task.state = State.FAILED;
                        task.reason = outcome;
                    }
                }
                task.stopped.complete(null);
            });
        }
    }

    void stop(Key key) {
        Running task = entries.get(key);
        if (task == null) {
            return;
        }
        if (task.state == State.FAILED) {
            entries.remove(key);
            return;
        }
        task.requestStop();
        task.state = State.STOPPING;
    }

    List<Status> status() {
        return entries.entrySet().stream().map(entry -> {
            var task = entry.getValue();
            State state = task.state == State.READY && !listenerEnabled(task.lease) ? State.DISABLED : task.state;
            return new Status(entry.getKey(), task.profileName, state, task.reason, task.attempt);
        }).toList();
    }

    boolean isReady(Status status) {
        var task = entries.get(status.key());
        var lease = task == null ? null : task.lease;
        return listenerEnabled(lease) && task.state == State.READY && task.attempt.equals(status.attempt());
    }

    private static boolean listenerEnabled(ApacheMinaSshConnectionSetup.ChannelLease<AutoCloseable> lease) {
        return lease != null && lease.isOpen()
                && (!(lease.channel() instanceof SshForwardingRegistry.Handle listener) || listener.isEnabled());
    }

    public boolean hasActiveTunnels() {
        return entries.values().stream().anyMatch(task -> task.state != State.FAILED);
    }

    public CompletionStage<Void> shutdown() {
        closed = true;
        List<CompletableFuture<Void>> pending = entries.values().stream().map(value -> value.stopped).toList();
        List.copyOf(entries.keySet()).forEach(this::stop);
        return CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new));
    }
}
