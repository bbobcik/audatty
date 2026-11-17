package cz.auderis.audatty.ssh;

import com.google.inject.Singleton;
import org.apache.sshd.client.session.forward.PortForwardingTracker;
import org.apache.sshd.common.util.net.SshdSocketAddress;

import java.io.IOException;
import java.net.SocketAddress;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Owns runtime forwarding rules on their existing, authenticated transports. */
@Singleton
public final class SshForwardingRegistry {
    public enum State { ENABLED, DISABLED, ENABLING, DISABLING, FAILED }
    public enum ToggleResult { CHANGED, STALE, CONFIRM_CLIENTS, START_FAILED, STOP_FAILED }

    public record Snapshot(UUID id, UUID ownerAttempt, SshConnectionPurpose ownerPurpose,
                           SshPortForwardingRule rule, String sourceHost, int sourcePort,
                           long generation, State state, SshForwardingMetrics.Snapshot metrics) {}

    public interface Handle extends java.io.Closeable {
        boolean isEnabled();
    }

    private final java.util.Map<UUID, Entry> listeners = new ConcurrentHashMap<>();

    public List<Snapshot> snapshot() {
        return listeners.values().stream().filter(entry -> !entry.retired.get() && entry.transport.session().isOpen())
                .map(Entry::snapshot).toList();
    }

    public CompletableFuture<ToggleResult> setEnabled(UUID id, long expectedGeneration, boolean enabled,
                                                       boolean disconnectClients) {
        var entry = listeners.get(id);
        if (entry == null) return CompletableFuture.completedFuture(ToggleResult.STALE);
        var complete = new CompletableFuture<ToggleResult>();
        Thread.startVirtualThread(() -> {
            try {
                complete.complete(entry.setEnabled(expectedGeneration, enabled, disconnectClients));
            } catch (RuntimeException failure) {
                complete.completeExceptionally(failure);
            }
        });
        return complete;
    }

    boolean hasMatchingListener(SshConnectionBinding binding, SshPortForwardingRule rule) {
        var key = Key.from(binding, rule);
        return listeners.values().stream().anyMatch(listener -> key.equals(listener.key) && listener.isEnabled());
    }

    Handle start(ApacheMinaSshTransport transport, SshPortForwardingRule rule) throws IOException {
        var listener = new Entry(transport, rule);
        listener.open();
        listener.status = new Status(0, State.ENABLED);
        listeners.put(listener.id, listener);
        return listener;
    }

    private record Status(long generation, State state) {}

    private final class Entry implements Handle {
        final UUID id = UUID.randomUUID();
        final ApacheMinaSshTransport transport;
        final SshPortForwardingRule rule;
        final Key key;
        final SshForwardingMetrics metrics;
        final SshForwardingMetrics.Counter counter;
        final AtomicBoolean retired = new AtomicBoolean();
        volatile Status status = new Status(0, State.ENABLING);
        volatile SshdSocketAddress source;
        private volatile PortForwardingTracker tracker;
        private SshForwardingMetrics.Binding metricsBinding;

        Entry(ApacheMinaSshTransport transport, SshPortForwardingRule rule) {
            this.transport = transport;
            this.rule = rule;
            key = Key.from(transport.binding(), rule);
            metrics = SshForwardingMetrics.get(transport.session());
            counter = new SshForwardingMetrics.Counter(rule.kind());
            source = new SshdSocketAddress(rule.bindHost(), rule.bindPort());
        }

        Snapshot snapshot() {
            var seen = status;
            var address = source;
            return new Snapshot(id, transport.binding().attemptId(), transport.binding().purpose(), rule,
                    address.getHostName(), address.getPort(), seen.generation(), seen.state(), counter.snapshot());
        }

        void open() throws IOException {
            var address = new SshdSocketAddress(rule.bindHost(), rule.bindPort());
            var target = rule.kind() == SshPortForwardingKind.DYNAMIC ? null
                    : new SshdSocketAddress(rule.targetHost(), rule.targetPort());
            var approvedTarget = rule.kind() == SshPortForwardingKind.REMOTE ? target : null;
            counter.startAdmission();
            metricsBinding = metrics.bind(address, approvedTarget, counter);
            try {
                var session = transport.session();
                tracker = switch (rule.kind()) {
                    case LOCAL -> session.createLocalPortForwardingTracker(address, target);
                    case REMOTE -> session.createRemotePortForwardingTracker(address, target);
                    case DYNAMIC -> session.createDynamicPortForwardingTracker(address);
                };
                source = tracker.getBoundAddress();
            } catch (IOException | RuntimeException failure) {
                metrics.unbind(metricsBinding);
                metricsBinding = null;
                counter.stopAdmission(true);
                throw failure;
            }
        }

        synchronized ToggleResult setEnabled(long revision, boolean enable, boolean disconnectClients) {
            if (retired.get() || !transport.session().isOpen() || revision != status.generation()) return ToggleResult.STALE;
            if (enable && status.state() == State.DISABLED) {
                status = new Status(revision + 1, State.ENABLING);
                try {
                    open();
                    status = new Status(revision + 1, State.ENABLED);
                    return ToggleResult.CHANGED;
                } catch (IOException | RuntimeException failure) {
                    status = new Status(revision + 1, State.DISABLED);
                    return ToggleResult.START_FAILED;
                }
            }
            if (enable || status.state() != State.ENABLED) return ToggleResult.STALE;
            if (!counter.stopAdmission(disconnectClients)) return ToggleResult.CONFIRM_CLIENTS;
            status = new Status(revision + 1, State.DISABLING);
            try {
                closeListener();
                status = new Status(revision + 1, State.DISABLED);
                return ToggleResult.CHANGED;
            } catch (IOException | RuntimeException failure) {
                status = new Status(revision + 1, State.FAILED);
                return ToggleResult.STOP_FAILED;
            }
        }

        private void closeListener() throws IOException {
            var owned = tracker;
            if (metricsBinding != null) {
                metrics.unbind(metricsBinding);
                metricsBinding = null;
            }
            try {
                if (owned != null) owned.close();
            } finally {
                tracker = null;
                counter.closeClients();
            }
        }

        @Override public boolean isEnabled() {
            var owned = tracker;
            return !retired.get() && status.state() == State.ENABLED && owned != null
                    && owned.isOpen() && transport.session().isOpen();
        }

        @Override public synchronized void close() throws IOException {
            if (!retired.compareAndSet(false, true)) return;
            listeners.remove(id, this);
            counter.stopAdmission(true);
            closeListener();
        }
    }

    private record Key(List<SshConnectionBinding.Hop> verifiedPath, SocketAddress peer, SshPortForwardingKind kind,
                       String bindHost, int bindPort, String targetHost, int targetPort) {
        static Key from(SshConnectionBinding binding, SshPortForwardingRule rule) {
            return new Key(binding.verifiedPath(), binding.directPeer(), rule.kind(), rule.bindHost(),
                    rule.bindPort(), rule.targetHost(), rule.targetPort());
        }
    }
}
