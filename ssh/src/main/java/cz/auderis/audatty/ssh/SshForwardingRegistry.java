package cz.auderis.audatty.ssh;

import com.google.inject.Singleton;
import org.apache.sshd.client.session.forward.PortForwardingTracker;
import org.apache.sshd.common.util.net.SshdSocketAddress;

import java.io.IOException;
import java.net.SocketAddress;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Tracks live Audatty-owned listeners across terminal sessions and named tunnels. */
@Singleton
public final class SshForwardingRegistry {
    private final Set<Listener> listeners = ConcurrentHashMap.newKeySet();

    public record Snapshot(java.util.UUID id, java.util.UUID ownerAttempt, SshPortForwardingRule rule,
                           String sourceHost, int sourcePort, SshForwardingMetrics.Snapshot metrics) {}

    public List<Snapshot> snapshot() {
        return listeners.stream().filter(value -> value.tracker().isOpen())
                .map(value -> new Snapshot(value.id(), value.ownerAttempt(), value.rule(),
                        value.tracker().getBoundAddress().getHostName(), value.tracker().getBoundAddress().getPort(),
                        value.counter().snapshot())).toList();
    }

    boolean hasMatchingListener(SshConnectionBinding binding, SshPortForwardingRule rule) {
        var key = Key.from(binding, rule);
        return listeners.stream().anyMatch(listener -> key.equals(listener.key())
                && listener.tracker().isOpen() && listener.tracker().getClientSession().isOpen());
    }

    AutoCloseable start(ApacheMinaSshTransport transport, SshPortForwardingRule rule) throws IOException {
        var key = Key.from(transport.binding(), rule);
        var session = transport.session();
        var address = new SshdSocketAddress(rule.bindHost(), rule.bindPort());
        var metrics = SshForwardingMetrics.get(session);
        var counter = new SshForwardingMetrics.Counter(rule.kind());
        var target = rule.kind() == SshPortForwardingKind.REMOTE
                ? new SshdSocketAddress(rule.targetHost(), rule.targetPort()) : null;
        var binding = metrics.bind(address, target, counter);
        PortForwardingTracker tracker;
        try {
            tracker = switch (rule.kind()) {
                case LOCAL -> session.createLocalPortForwardingTracker(address,
                        new SshdSocketAddress(rule.targetHost(), rule.targetPort()));
                case REMOTE -> session.createRemotePortForwardingTracker(address,
                        new SshdSocketAddress(rule.targetHost(), rule.targetPort()));
                case DYNAMIC -> session.createDynamicPortForwardingTracker(address);
            };
        } catch (IOException | RuntimeException failure) {
            metrics.unbind(binding);
            throw failure;
        }
        var listener = new Listener(key, tracker, java.util.UUID.randomUUID(), transport.binding().attemptId(), rule, counter);
        listeners.add(listener);
        return () -> {
            listeners.remove(listener);
            metrics.unbind(binding);
            try {
                tracker.close();
            } finally {
                counter.closeClients();
            }
        };
    }

    private record Listener(Key key, PortForwardingTracker tracker, java.util.UUID id, java.util.UUID ownerAttempt,
                            SshPortForwardingRule rule, SshForwardingMetrics.Counter counter) {}

    private record Key(List<SshConnectionBinding.Hop> verifiedPath, SocketAddress peer, SshPortForwardingKind kind,
                       String bindHost, int bindPort, String targetHost, int targetPort) {
        static Key from(SshConnectionBinding binding, SshPortForwardingRule rule) {
            return new Key(binding.verifiedPath(), binding.directPeer(), rule.kind(), rule.bindHost(),
                    rule.bindPort(), rule.targetHost(), rule.targetPort());
        }
    }
}
