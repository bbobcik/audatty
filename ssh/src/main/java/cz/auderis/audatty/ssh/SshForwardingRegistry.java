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

    boolean hasMatchingListener(SshConnectionBinding binding, SshPortForwardingRule rule) {
        var key = Key.from(binding, rule);
        return listeners.stream().anyMatch(listener -> key.equals(listener.key())
                && listener.tracker().isOpen() && listener.tracker().getClientSession().isOpen());
    }

    AutoCloseable start(ApacheMinaSshTransport transport, SshPortForwardingRule rule) throws IOException {
        var key = Key.from(transport.binding(), rule);
        var session = transport.session();
        var address = new SshdSocketAddress(rule.bindHost(), rule.bindPort());
        PortForwardingTracker tracker = switch (rule.kind()) {
            case LOCAL -> session.createLocalPortForwardingTracker(address,
                    new SshdSocketAddress(rule.targetHost(), rule.targetPort()));
            case REMOTE -> session.createRemotePortForwardingTracker(address,
                    new SshdSocketAddress(rule.targetHost(), rule.targetPort()));
            case DYNAMIC -> session.createDynamicPortForwardingTracker(address);
        };
        var listener = new Listener(key, tracker);
        listeners.add(listener);
        return () -> {
            listeners.remove(listener);
            tracker.close();
        };
    }

    private record Listener(Key key, PortForwardingTracker tracker) {}

    private record Key(List<SshConnectionBinding.Hop> verifiedPath, SocketAddress peer, SshPortForwardingKind kind,
                       String bindHost, int bindPort, String targetHost, int targetPort) {
        static Key from(SshConnectionBinding binding, SshPortForwardingRule rule) {
            return new Key(binding.verifiedPath(), binding.directPeer(), rule.kind(), rule.bindHost(),
                    rule.bindPort(), rule.targetHost(), rule.targetPort());
        }
    }
}
