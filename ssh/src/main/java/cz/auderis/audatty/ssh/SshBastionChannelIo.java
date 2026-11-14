package cz.auderis.audatty.ssh;

import org.apache.sshd.client.channel.ChannelDirectTcpip;
import org.apache.sshd.common.AttributeRepository;
import org.apache.sshd.common.Factory;
import org.apache.sshd.common.FactoryManager;
import org.apache.sshd.common.channel.BufferedIoOutputStream;
import org.apache.sshd.common.io.DefaultIoConnectFuture;
import org.apache.sshd.common.io.IoAcceptor;
import org.apache.sshd.common.io.IoConnectFuture;
import org.apache.sshd.common.io.IoConnector;
import org.apache.sshd.common.io.IoHandler;
import org.apache.sshd.common.io.IoServiceEventListener;
import org.apache.sshd.common.io.IoServiceFactory;
import org.apache.sshd.common.io.IoServiceFactoryFactory;
import org.apache.sshd.common.io.IoSession;
import org.apache.sshd.common.io.IoWriteFuture;
import org.apache.sshd.common.util.buffer.Buffer;
import org.apache.sshd.common.util.buffer.ByteArrayBuffer;
import org.apache.sshd.common.util.closeable.AbstractCloseable;
import org.apache.sshd.common.util.threads.CloseableExecutorService;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Transfers one nested MINA client connection over an SSH direct-tcpip channel without a local listener. */
final class SshBastionChannelIo implements IoServiceFactoryFactory {

    private final ChannelDirectTcpip channel;
    private final InetSocketAddress remote;
    private final AtomicBoolean claimed = new AtomicBoolean();

    SshBastionChannelIo(ChannelDirectTcpip channel, SshReviewedRoute.Hop target) {
        this.channel = channel;
        this.remote = InetSocketAddress.createUnresolved(target.host(), target.port());
    }

    @Override
    public IoServiceFactory create(FactoryManager manager) {
        return new Services();
    }

    @Override
    public void setExecutorServiceFactory(Factory<CloseableExecutorService> factory) {
        // The outer channel owns asynchronous output; the nested byte pump uses one virtual thread.
    }

    private final class Services extends AbstractCloseable implements IoServiceFactory {
        private Connector connector;
        private IoServiceEventListener listener;

        @Override
        public synchronized IoConnector createConnector(IoHandler handler) {
            if (connector != null || isClosing()) {
                throw new IllegalStateException("A bastion channel has one nested SSH connection");
            }
            connector = new Connector(handler);
            return connector;
        }

        @Override
        public IoAcceptor createAcceptor(IoHandler handler) {
            throw new UnsupportedOperationException("The bastion channel cannot listen for other connections");
        }

        @Override public IoServiceEventListener getIoServiceEventListener() { return listener; }
        @Override public void setIoServiceEventListener(IoServiceEventListener listener) { this.listener = listener; }

        @Override
        protected synchronized void doCloseImmediately() {
            if (connector != null) {
                connector.close(true);
            }
            super.doCloseImmediately();
        }
    }

    private final class Connector extends AbstractCloseable implements IoConnector {
        private final IoHandler handler;
        private volatile NestedSession session;
        private IoServiceEventListener listener;

        Connector(IoHandler handler) {
            this.handler = handler;
        }

        @Override
        public synchronized IoConnectFuture connect(SocketAddress destination, AttributeRepository context, SocketAddress localAddress) {
            var result = new DefaultIoConnectFuture(remote, null);
            if (isClosing() || !matches(destination) || localAddress != null || !claimed.compareAndSet(false, true)) {
                result.setException(new IOException("Nested connection must use the reviewed next hop"));
                return result;
            }
            try {
                var attached = new NestedSession(this, handler);
                session = attached;
                if (context != null) {
                    attached.setAttribute(AttributeRepository.class, context);
                }
                handler.sessionCreated(attached);
                result.setSession(attached);
                attached.startReading();
            } catch (Exception failure) {
                result.setException(failure);
                close(true);
            }
            return result;
        }

        private boolean matches(SocketAddress destination) {
            return destination instanceof InetSocketAddress address && remote.getPort() == address.getPort()
                    && remote.getHostString().equalsIgnoreCase(address.getHostString());
        }

        @Override public Map<Long, IoSession> getManagedSessions() {
            var current = session;
            return current == null || current.isClosing() ? Map.of() : Map.of(current.getId(), current);
        }

        @Override public IoServiceEventListener getIoServiceEventListener() { return listener; }
        @Override public void setIoServiceEventListener(IoServiceEventListener listener) { this.listener = listener; }

        @Override
        protected synchronized void doCloseImmediately() {
            if (session != null) {
                session.close(true);
            }
            super.doCloseImmediately();
        }
    }

    private final class NestedSession extends AbstractCloseable implements IoSession {
        private final Connector connector;
        private final IoHandler handler;
        private final BufferedIoOutputStream output;
        private final Map<Object, Object> attributes = new ConcurrentHashMap<>();
        private final Object readerLock = new Object();
        private boolean suspended;

        NestedSession(Connector connector, IoHandler handler) {
            this.connector = connector;
            this.handler = handler;
            output = new BufferedIoOutputStream("nested-ssh", channel.getChannelId(), channel.getAsyncIn(),
                    1_048_576, Duration.ofSeconds(15));
        }

        void startReading() {
            Thread.ofVirtual().name("audatty-nested-ssh-reader").start(this::read);
        }

        private void read() {
            try {
                var stream = channel.getAsyncOut();
                var buffer = new ByteArrayBuffer(8192);
                while (!isClosing()) {
                    synchronized (readerLock) {
                        while (suspended && !isClosing()) {
                            readerLock.wait();
                        }
                    }
                    if (isClosing()) {
                        break;
                    }
                    buffer.clear(false);
                    var result = stream.read(buffer);
                    result.awaitUninterruptibly();
                    if (result.getRead() < 0 || result.getException() != null) {
                        break;
                    }
                    handler.messageReceived(this, buffer);
                }
            } catch (Exception failure) {
                if (!isClosing()) {
                    try {
                        handler.exceptionCaught(this, failure);
                    } catch (Exception ignored) {
                        // The parent transport owns cleanup even if its child handler fails.
                    }
                }
            } finally {
                close(true);
            }
        }

        @Override
        public IoWriteFuture writeBuffer(Buffer buffer) throws IOException {
            if (isClosing() || channel.isClosing()) {
                throw new IOException("Bastion channel closed");
            }
            return output.writeBuffer(ByteArrayBuffer.getCompactClone(buffer.array(), buffer.rpos(), buffer.available()));
        }

        @Override public long getId() { return 1; }
        @Override public SocketAddress getLocalAddress() { return channel.getClientSession().getIoSession().getLocalAddress(); }
        @Override public SocketAddress getRemoteAddress() { return remote; }
        @Override public SocketAddress getAcceptanceAddress() { return null; }
        @Override public IoConnector getService() { return connector; }
        @Override public Object getAttribute(Object key) { return attributes.get(key); }
        @Override public Object setAttribute(Object key, Object value) { return attributes.put(key, value); }
        @Override public Object setAttributeIfAbsent(Object key, Object value) { return attributes.putIfAbsent(key, value); }
        @Override public Object removeAttribute(Object key) { return attributes.remove(key); }
        @Override public void shutdownOutputStream() { output.close(false); }

        @Override
        public void suspendRead() {
            synchronized (readerLock) {
                suspended = true;
            }
        }

        @Override
        public void resumeRead() {
            synchronized (readerLock) {
                suspended = false;
                readerLock.notifyAll();
            }
        }

        @Override
        protected void doCloseImmediately() {
            resumeRead();
            channel.close(false);
            try {
                handler.sessionClosed(this);
            } catch (Exception ignored) {
                // Authentication and channel ownership are closed by the route lease.
            } finally {
                super.doCloseImmediately();
            }
        }
    }
}
