package cz.auderis.audatty.ssh;

import org.apache.sshd.client.session.AbstractClientSession;
import org.apache.sshd.client.session.ClientConnectionService;
import org.apache.sshd.client.session.ClientConnectionServiceFactory;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.AttributeRepository.AttributeKey;
import org.apache.sshd.common.Service;
import org.apache.sshd.common.SshConstants;
import org.apache.sshd.common.channel.Channel;
import org.apache.sshd.common.channel.ChannelListener;
import org.apache.sshd.common.channel.throttle.ChannelStreamWriter;
import org.apache.sshd.common.channel.throttle.ChannelStreamWriterResolver;
import org.apache.sshd.common.forward.TcpipClientChannel;
import org.apache.sshd.server.forward.TcpipServerChannel;
import org.apache.sshd.common.io.IoWriteFuture;
import org.apache.sshd.common.session.Session;
import org.apache.sshd.common.util.buffer.Buffer;
import org.apache.sshd.common.util.net.SshdSocketAddress;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/** Counts payload at the forwarding channel boundary of one authenticated SSH transport. */
public final class SshForwardingMetrics implements ChannelListener {
    private static final AttributeKey<SshForwardingMetrics> KEY = new AttributeKey<>();
    private final Map<Counter, Binding> listeners = new ConcurrentHashMap<>();
    private final AtomicLong channelSequence = new AtomicLong();
    private final Map<Channel, Long> opening = new ConcurrentHashMap<>();
    private final Map<Long, Counter> openChannels = new ConcurrentHashMap<>();

    public record Snapshot(int connectedClients, long sourceToTargetBytes, long targetToSourceBytes) {}

    static final class Counter {
        private final boolean remote;
        private final Set<Channel> channels = ConcurrentHashMap.newKeySet();
        private final AtomicLong outgoing = new AtomicLong();
        private final AtomicLong incoming = new AtomicLong();
        private boolean admitting;

        Counter(SshPortForwardingKind kind) { remote = kind == SshPortForwardingKind.REMOTE; }

        Snapshot snapshot() {
            return new Snapshot(channels.size(), remote ? incoming.get() : outgoing.get(),
                    remote ? outgoing.get() : incoming.get());
        }

        synchronized void startAdmission() { admitting = true; }

        synchronized boolean stopAdmission(boolean disconnectClients) {
            if (!disconnectClients && !channels.isEmpty()) return false;
            admitting = false;
            return true;
        }

        synchronized boolean admitting() { return admitting; }

        void closeClients() throws IOException {
            var clients = Set.copyOf(channels);
            var ports = clients.stream().filter(TcpipServerChannel.class::isInstance)
                    .map(TcpipServerChannel.class::cast).map(TcpipServerChannel::getPort)
                    .filter(java.util.Objects::nonNull)
                    .map(org.apache.sshd.common.forward.ChannelToPortHandler::getPortSession).toList();
            var closing = clients.stream().map(channel -> channel.close(false)).toList();
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
            for (var close : closing) {
                awaitClosure(close, deadline);
            }
            for (var port : ports) awaitClosure(port.close(true), deadline);
        }

        private static void awaitClosure(org.apache.sshd.common.future.CloseFuture close, long deadline) throws IOException {
            long millis = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
            if (!close.await(Math.max(1, millis))) throw new IOException("A forwarding channel did not close");
        }
    }

    record Binding(SshdSocketAddress address, SshdSocketAddress approvedTarget, Counter counter,
                   long registeredSequence) {
        boolean acceptsBirth(long birth) {
            return birth > registeredSequence && counter.admitting();
        }

        boolean matches(SshdSocketAddress requested, boolean remote) {
            if (counter.remote != remote || address.getPort() != requested.getPort()) return false;
            String expected = address.getHostName();
            String actual = requested.getHostName();
            return expected.isBlank() || expected.equals("0.0.0.0") || expected.equals("::")
                    || expected.equalsIgnoreCase(actual)
                    || expected.equalsIgnoreCase("localhost") && (actual.equals("127.0.0.1") || actual.equals("::1"))
                    || actual.equalsIgnoreCase("localhost") && (expected.equals("127.0.0.1") || expected.equals("::1"));
        }
    }

    static SshForwardingMetrics get(ClientSession session) {
        return session.computeAttributeIfAbsent(KEY, _ -> {
            var result = new SshForwardingMetrics();
            session.addChannelListener(result);
            return result;
        });
    }

    Binding bind(SshdSocketAddress address, SshdSocketAddress approvedTarget, Counter counter) {
        var binding = new Binding(address, approvedTarget, counter, channelSequence.get());
        listeners.put(counter, binding);
        return binding;
    }

    long nextChannelSequence() {
        return channelSequence.incrementAndGet();
    }

    static boolean allowsRemoteTarget(Session session, SshdSocketAddress address) {
        var metrics = session.getAttribute(KEY);
        return metrics != null && metrics.listeners.values().stream().anyMatch(listener ->
                address.equals(listener.approvedTarget()) && listener.counter().admitting());
    }

    void unbind(Counter counter) {
        listeners.remove(counter);
    }

    @Override
    public void channelInitialized(Channel channel) {
        if (channel instanceof TcpipClientChannel || channel instanceof TcpipServerChannel) {
            // An asynchronous open can finish after its original listener has been replaced.
            opening.put(channel, nextChannelSequence());
        }
    }

    @Override
    public void channelOpenSuccess(Channel channel) {
        var birth = opening.remove(channel);
        SshdSocketAddress entrance;
        boolean remote;
        if (channel instanceof TcpipClientChannel client) {
            entrance = client.getTunnelEntrance();
            remote = false;
        } else if (channel instanceof TcpipServerChannel server) {
            entrance = server.getTunnelEntrance();
            remote = true;
        } else {
            return;
        }
        if (entrance == null) return;
        boolean managedEntrance = false;
        Binding matched = null;
        for (Binding candidate : listeners.values()) {
            if (!candidate.matches(entrance, remote)) continue;
            managedEntrance = true;
            if (birth == null || !candidate.acceptsBirth(birth)) continue;
            if (matched != null) {
                rejectChannel(channel);
                return;
            }
            matched = candidate;
        }
        if (matched != null) {
            var counter = matched.counter();
            synchronized (counter) {
                if (listeners.get(counter) == matched && matched.acceptsBirth(birth)) {
                    counter.channels.add(channel);
                    openChannels.put(channel.getChannelId(), counter);
                    return;
                }
            }
        }
        if (managedEntrance) rejectChannel(channel);
    }

    private static void rejectChannel(Channel channel) {
        var port = channel instanceof TcpipServerChannel server ? server.getPort() : null;
        var closing = channel.close(false);
        if (port != null) closing.addListener(_ -> port.getPortSession().close(true));
    }

    @Override
    public void channelClosed(Channel channel, Throwable reason) {
        opening.remove(channel);
        var counter = openChannels.remove(channel.getChannelId());
        if (counter != null) counter.channels.remove(channel);
    }

    @Override
    public void channelOpenFailure(Channel channel, Throwable reason) {
        opening.remove(channel);
    }

    static ChannelStreamWriter writer(Channel channel, byte command) {
        var delegate = ChannelStreamWriterResolver.NONE.resolveChannelStreamWriter(channel, command);
        if (command != SshConstants.SSH_MSG_CHANNEL_DATA
                || !(channel instanceof TcpipClientChannel || channel instanceof TcpipServerChannel)) return delegate;
        return new ChannelStreamWriter() {
            @Override public boolean isOpen() { return delegate.isOpen(); }
            @Override public void close() throws IOException {
                if (delegate != channel) delegate.close();
            }
            @Override public IoWriteFuture writeData(Buffer buffer) throws IOException {
                var metrics = channel.getSession().getAttribute(KEY);
                var counter = metrics == null ? null : metrics.openChannels.get(channel.getChannelId());
                int bytes = Math.max(0, buffer.available() - 9);
                var result = delegate.writeData(buffer);
                if (counter != null) result.addListener(written -> {
                    if (written.isWritten()) counter.outgoing.addAndGet(bytes);
                });
                return result;
            }
        };
    }

    static final class ConnectionFactory extends ClientConnectionServiceFactory {
        @Override public Service create(Session session) throws IOException {
            var service = new ClientConnectionService((AbstractClientSession) session) {
                @Override public void channelData(Buffer buffer) throws IOException {
                    var metrics = session.getAttribute(KEY);
                    Counter counter = null;
                    long bytes = 0;
                    if (metrics != null && buffer.available() >= 8) {
                        int position = buffer.rpos();
                        counter = metrics.openChannels.get(buffer.getUInt());
                        bytes = buffer.getUInt();
                        buffer.rpos(position);
                    }
                    super.channelData(buffer);
                    if (counter != null) counter.incoming.addAndGet(bytes);
                }
            };
            service.addPortForwardingEventListenerManager(this);
            return service;
        }
    }
}
