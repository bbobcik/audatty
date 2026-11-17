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
    private final Set<Binding> listeners = ConcurrentHashMap.newKeySet();
    private final Map<Long, Counter> openChannels = new ConcurrentHashMap<>();

    public record Snapshot(int connectedClients, long sourceToTargetBytes, long targetToSourceBytes) {}

    static final class Counter {
        private final boolean remote;
        private final Set<Channel> channels = ConcurrentHashMap.newKeySet();
        private final AtomicLong outgoing = new AtomicLong();
        private final AtomicLong incoming = new AtomicLong();

        Counter(SshPortForwardingKind kind) { remote = kind == SshPortForwardingKind.REMOTE; }

        Snapshot snapshot() {
            return new Snapshot(channels.size(), remote ? incoming.get() : outgoing.get(),
                    remote ? outgoing.get() : incoming.get());
        }

        void closeClients() {
            for (Channel channel : Set.copyOf(channels)) channel.close(true);
        }
    }

    record Binding(SshdSocketAddress address, SshdSocketAddress approvedTarget, Counter counter) {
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
        var binding = new Binding(address, approvedTarget, counter);
        listeners.add(binding);
        return binding;
    }

    static boolean allowsRemoteTarget(Session session, SshdSocketAddress address) {
        var metrics = session.getAttribute(KEY);
        return metrics != null && metrics.listeners.stream().anyMatch(listener -> address.equals(listener.approvedTarget()));
    }

    void unbind(Binding binding) {
        listeners.remove(binding);
    }

    @Override
    public void channelOpenSuccess(Channel channel) {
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
        Binding matched = null;
        for (Binding candidate : listeners) {
            if (!candidate.matches(entrance, remote)) continue;
            if (matched != null) return;
            matched = candidate;
        }
        if (matched != null) {
            var counter = matched.counter();
            counter.channels.add(channel);
            openChannels.put(channel.getChannelId(), counter);
            if (!listeners.contains(matched)) channel.close(true);
        }
    }

    @Override
    public void channelClosed(Channel channel, Throwable reason) {
        var counter = openChannels.remove(channel.getChannelId());
        if (counter != null) counter.channels.remove(channel);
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
