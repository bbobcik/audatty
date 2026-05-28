package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.channel.ChannelShell;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.channel.PtyChannelConfiguration;

import com.google.inject.Inject;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ApacheMinaSshShellSessionConnector implements SshShellSessionConnector {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration AUTH_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration OPEN_TIMEOUT = Duration.ofSeconds(15);

    private final SshClientFactory clientFactory;
    private final HostKeyPolicy hostKeyPolicy;
    private final ExecutorService readerExecutor;

    @Inject
    public ApacheMinaSshShellSessionConnector(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy) {
        this.clientFactory = clientFactory;
        this.hostKeyPolicy = hostKeyPolicy;
        this.readerExecutor = Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("audatty-ssh-reader-", 0).factory());
    }

    @Override
    public SshShellSession connect(
            SshConnectionParameters parameters,
            TerminalSize initialSize,
            SshShellSessionListener listener
    ) throws IOException {
        listener.onEvent(SshShellSessionEvent.state(SshConnectionState.CONNECTING));
        SshClient client = clientFactory.createClient();
        configureHostKeyPolicy(client, parameters);
        configureAuthentication(client, parameters.authentication());
        client.start();
        ClientSession session = client.connect(parameters.username(), parameters.host(), parameters.port())
                .verify(CONNECT_TIMEOUT)
                .getSession();
        authenticate(session, parameters.authentication());
        ChannelShell channel = session.createShellChannel(pty(initialSize), Map.of());
        channel.setRedirectErrorStream(true);
        channel.open().verify(OPEN_TIMEOUT);
        ApacheMinaSshShellSession shellSession = new ApacheMinaSshShellSession(client, session, channel, listener);
        shellSession.startOutputReader(readerExecutor);
        listener.onEvent(SshShellSessionEvent.state(SshConnectionState.CONNECTED));
        return shellSession;
    }

    private void configureHostKeyPolicy(SshClient client, SshConnectionParameters parameters) {
        client.setServerKeyVerifier((session, remoteAddress, serverKey) -> {
            try {
                return hostKeyPolicy.verify(parameters.host(), parameters.port(), serverKey).accepted();
            } catch (IOException exception) {
                return false;
            }
        });
    }

    private void configureAuthentication(SshClient client, SshAuthentication authentication) throws IOException {
        if (authentication instanceof SshAuthentication.PublicKeyFile publicKeyFile) {
            try {
                SshClient.setKeyPairProvider(client, publicKeyFile.privateKeyFile(), false, false, null);
            } catch (java.security.GeneralSecurityException exception) {
                throw new IOException("Unable to load SSH private key", exception);
            }
        }
    }

    private void authenticate(ClientSession session, SshAuthentication authentication) throws IOException {
        if (authentication instanceof SshAuthentication.Password password) {
            session.addPasswordIdentity(new String(password.password()));
        }
        session.auth().verify(AUTH_TIMEOUT);
    }

    private PtyChannelConfiguration pty(TerminalSize size) {
        PtyChannelConfiguration pty = new PtyChannelConfiguration();
        pty.setPtyType("xterm-256color");
        pty.setPtyColumns(size.columns());
        pty.setPtyLines(size.rows());
        return pty;
    }

    private static final class ApacheMinaSshShellSession implements SshShellSession {

        private final SshClient client;
        private final ClientSession session;
        private final ChannelShell channel;
        private final SshShellSessionListener listener;
        private volatile SshConnectionState state;

        private ApacheMinaSshShellSession(
                SshClient client,
                ClientSession session,
                ChannelShell channel,
                SshShellSessionListener listener
        ) {
            this.client = client;
            this.session = session;
            this.channel = channel;
            this.listener = listener;
            this.state = SshConnectionState.CONNECTED;
        }

        @Override
        public SshConnectionState state() {
            return state;
        }

        @Override
        public void write(byte[] bytes) throws IOException {
            OutputStream input = channel.getInvertedIn();
            input.write(bytes);
            input.flush();
        }

        @Override
        public void resize(TerminalSize size) throws IOException {
            channel.sendWindowChange(size.columns(), size.rows());
        }

        @Override
        public void close() throws IOException {
            state = SshConnectionState.DISCONNECTING;
            listener.onEvent(SshShellSessionEvent.state(state));
            try {
                channel.close();
                session.close();
            } finally {
                client.stop();
                state = SshConnectionState.DISCONNECTED;
                listener.onEvent(SshShellSessionEvent.state(state));
            }
        }

        private void startOutputReader(ExecutorService executor) {
            executor.submit(() -> {
                byte[] buffer = new byte[8192];
                try (InputStream output = channel.getInvertedOut()) {
                    int read;
                    while ((read = output.read(buffer)) >= 0) {
                        listener.onEvent(SshShellSessionEvent.output(java.util.Arrays.copyOf(buffer, read)));
                    }
                    listener.onEvent(new SshShellSessionEvent(SshShellSessionEventType.CLOSED, new byte[0], ""));
                } catch (IOException exception) {
                    state = SshConnectionState.FAILED;
                    listener.onEvent(SshShellSessionEvent.failure(exception));
                }
            });
        }
    }
}
