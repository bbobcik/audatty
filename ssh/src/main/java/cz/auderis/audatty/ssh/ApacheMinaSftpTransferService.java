package cz.auderis.audatty.ssh;

import com.google.inject.Inject;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.common.keyprovider.KeyIdentityProvider;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.security.KeyPair;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Apache MINA backed SFTP transfer service.
 */
@Slf4j
public final class ApacheMinaSftpTransferService implements SftpTransferService {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration AUTH_TIMEOUT = Duration.ofSeconds(15);

    private final SshClientFactory clientFactory;
    private final HostKeyPolicy hostKeyPolicy;
    private final SshPrivateKeyValidator privateKeyValidator;
    private final SftpTransferEngine transferEngine;
    private final ExecutorService transferExecutor;

    /**
     * Creates an SFTP service that preserves normal SSH authentication and host-key policy.
     */
    @Inject
    public ApacheMinaSftpTransferService(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy) {
        this.clientFactory = clientFactory;
        this.hostKeyPolicy = hostKeyPolicy;
        this.privateKeyValidator = new SshPrivateKeyValidator();
        this.transferEngine = new SftpTransferEngine();
        this.transferExecutor = Executors.newThreadPerTaskExecutor(Thread.ofVirtual()
                                                                         .name("audatty-sftp-", 0)
                                                                         .factory());
    }

    @Override
    public List<SftpFileEntry> list(SshConnectionParameters parameters, String remoteDirectory) throws IOException {
        String directory = normalizeDirectory(remoteDirectory);
        log.info("SFTP list started host={} port={} username={} directory={}", parameters.host(), parameters.port(), parameters.username(), directory);
        try (ConnectedSftp connected = connect(parameters)) {
            List<SftpFileEntry> entries = new ArrayList<>();
            for (SftpClient.DirEntry entry : connected.sftp.readDir(directory)) {
                String name = entry.getFilename();
                if (".".equals(name) || "..".equals(name)) {
                    continue;
                }
                SftpClient.Attributes attributes = entry.getAttributes();
                entries.add(new SftpFileEntry(
                        name,
                        childPath(directory, name),
                        attributes.isDirectory(),
                        attributes.getSize(),
                        modifiedTime(attributes)));
            }
            entries.sort(Comparator.comparing(SftpFileEntry::directory)
                                   .reversed()
                                   .thenComparing(SftpFileEntry::name, String.CASE_INSENSITIVE_ORDER));
            log.info("SFTP list completed host={} port={} username={} directory={} entries={}",
                    parameters.host(),
                    parameters.port(),
                    parameters.username(),
                    directory,
                    entries.size());
            return List.copyOf(entries);
        }
    }

    /**
     * Coordinates the normalize directory helper behavior for the surrounding workflow.
     */
    private static String normalizeDirectory(String remoteDirectory) {
        if (remoteDirectory == null || remoteDirectory.isBlank()) {
            return ".";
        }
        return remoteDirectory.trim();
    }

    /**
     * Coordinates the connect helper behavior for the surrounding workflow.
     */
    private ConnectedSftp connect(SshConnectionParameters parameters) throws IOException {
        log.info("SFTP connection started host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
        SshClient client = clientFactory.createClient();
        try {
            client.setServerKeyVerifier((session, remoteAddress, serverKey) -> {
                try {
                    var result = hostKeyPolicy.verify(parameters.host(), parameters.port(), serverKey);
                    log.debug("SFTP host-key verification completed host={} port={} status={}",
                            parameters.host(),
                            parameters.port(),
                            result.status());
                    return result.accepted();
                } catch (IOException exception) {
                    log.error("SFTP host-key verification failed host={} port={}", parameters.host(), parameters.port(), exception);
                    return false;
                }
            });
            configureAuthentication(client, parameters.authentication());
            client.start();
            log.trace("SFTP SSH client started");
            ClientSession session = client.connect(parameters.username(), parameters.host(), parameters.port())
                                          .verify(CONNECT_TIMEOUT)
                                          .getSession();
            log.info("SFTP transport connected host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
            authenticate(session, parameters.authentication());
            log.info("SFTP authentication succeeded host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
            SftpClient sftp = SftpClientFactory.instance()
                                               .createSftpClient(session);
            log.info("SFTP subsystem opened host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
            return new ConnectedSftp(client, session, sftp);
        } catch (IOException | RuntimeException exception) {
            log.warn("SFTP connection failed host={} port={} username={}", parameters.host(), parameters.port(), parameters.username(), exception);
            client.stop();
            throw exception;
        }
    }

    /**
     * Coordinates the child path helper behavior for the surrounding workflow.
     */
    private static String childPath(String directory, String name) {
        if (".".equals(directory)) {
            return name;
        }
        if (directory.endsWith("/")) {
            return directory + name;
        }
        return directory + '/' + name;
    }

    private static Instant modifiedTime(SftpClient.Attributes attributes) {
        return attributes.getModifyTime() == null ? Instant.EPOCH : attributes.getModifyTime()
                                                                              .toInstant();
    }

    /**
     * Coordinates the configure authentication helper behavior for the surrounding workflow.
     */
    private void configureAuthentication(SshClient client, SshAuthentication authentication) throws IOException {
        if (authentication instanceof SshAuthentication.PublicKeyFile(Path privateKeyFile)) {
            List<KeyPair> keyPairs = privateKeyValidator.loadKeyPairs(privateKeyFile);
            client.setKeyIdentityProvider(KeyIdentityProvider.wrapKeyPairs(keyPairs));
            log.debug("SFTP public-key authentication configured keyIdentityCount={}", keyPairs.size());
        }
    }

    /**
     * Coordinates the authenticate helper behavior for the surrounding workflow.
     */
    private void authenticate(ClientSession session, SshAuthentication authentication) throws IOException {
        if (authentication instanceof SshAuthentication.Password password) {
            session.addPasswordIdentity(new String(password.password()));
            log.trace("SFTP password authentication configured");
        } else if (authentication instanceof SshAuthentication.PublicKeyFile) {
            log.trace("SFTP public-key authentication configured");
        }
        session.auth()
               .verify(AUTH_TIMEOUT);
    }

    @Override
    public SftpTransferHandle download(
            SshConnectionParameters parameters,
            String remotePath,
            Path localPath,
            boolean overwrite,
            SftpTransferListener listener
    ) {
        TransferHandle handle = new TransferHandle();
        transferExecutor.submit(() -> runTransfer(handle, listener, transferContext(parameters, "DOWNLOAD", remotePath, localPath.toString()), () -> {
            log.info("SFTP download started host={} remote={} local={} overwrite={}", parameters.host(), remotePath, localPath, overwrite);
            try (ConnectedSftp connected = connect(parameters)) {
                transferEngine.download(new MinaRemoteFiles(connected.sftp), remotePath, localPath, overwrite, handle.cancelled, listener);
            }
            log.info("SFTP download completed remote={} local={}", remotePath, localPath);
        }));
        return handle;
    }

    private void runTransfer(TransferHandle handle, SftpTransferListener listener, TransferContext context, TransferWork work) {
        try {
            work.run();
            if (handle.cancelled()) {
                log.info("SFTP transfer cancelled host={} port={} username={} direction={} remote={} local={}",
                        context.host(),
                        context.port(),
                        context.username(),
                        context.direction(),
                        context.remotePath(),
                        context.localPath());
            } else {
                listener.onCompleted();
            }
        } catch (Exception exception) {
            log.warn("SFTP transfer failed host={} port={} username={} direction={} remote={} local={}",
                    context.host(),
                    context.port(),
                    context.username(),
                    context.direction(),
                    context.remotePath(),
                    context.localPath(),
                    exception);
            listener.onFailed(exception);
        }
    }

    /**
     * Coordinates the transfer context helper behavior for the surrounding workflow.
     */
    private static TransferContext transferContext(SshConnectionParameters parameters, String direction, String remotePath, String localPath) {
        return new TransferContext(
                parameters.host(),
                parameters.port(),
                parameters.username(),
                direction,
                remotePath,
                localPath);
    }

    @Override
    public SftpTransferHandle upload(
            SshConnectionParameters parameters,
            Path localPath,
            String remotePath,
            boolean overwrite,
            SftpTransferListener listener
    ) {
        TransferHandle handle = new TransferHandle();
        transferExecutor.submit(() -> runTransfer(handle, listener, transferContext(parameters, "UPLOAD", remotePath, localPath.toString()), () -> {
            log.info("SFTP upload started host={} local={} remote={} overwrite={}", parameters.host(), localPath, remotePath, overwrite);
            try (ConnectedSftp connected = connect(parameters)) {
                transferEngine.upload(new MinaRemoteFiles(connected.sftp), localPath, remotePath, overwrite, handle.cancelled, listener);
            }
            log.info("SFTP upload completed local={} remote={}", localPath, remotePath);
        }));
        return handle;
    }

    /**
     * Defines the contract for transfer work integrations in SSH transport code.
     */
    private interface TransferWork {
        void run() throws IOException;
    }

    /**
     * Carries transfer context data across SSH transport boundaries.
     */
    private record TransferContext(
            String host,
            int port,
            String username,
            String direction,
            String remotePath,
            String localPath) {
    }

    /**
     * Provides transfer handle behavior for SSH transport code.
     */
    private static final class TransferHandle implements SftpTransferHandle {

        private final AtomicBoolean cancelled = new AtomicBoolean(false);

        /**
         * {@inheritDoc}
         */
        @Override
        public void cancel() {
            cancelled.set(true);
            log.info("SFTP transfer handle cancelled");
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean cancelled() {
            return cancelled.get();
        }
    }

    /**
     * Provides connected sftp behavior for the surrounding package.
     */
    private record ConnectedSftp(SshClient client, ClientSession session, SftpClient sftp) implements AutoCloseable {

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException {
            try {
                sftp.close();
                session.close();
            } finally {
                client.stop();
                log.debug("SFTP connection closed");
            }
        }
    }

    /**
     * Provides mina remote files behavior for the surrounding package.
     */
    private record MinaRemoteFiles(SftpClient client) implements SftpTransferEngine.RemoteFiles {

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean exists(String remotePath) throws IOException {
            try {
                client.stat(remotePath);
                log.trace("SFTP remote path exists remotePath={}", remotePath);
                return true;
            } catch (IOException exception) {
                log.trace("SFTP remote path does not exist or cannot be stated remotePath={}", remotePath, exception);
                return false;
            }
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public long size(String remotePath) throws IOException {
            return client.stat(remotePath)
                         .getSize();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public InputStream read(String remotePath) throws IOException {
            return client.read(remotePath);
        }

        @Override
        public OutputStream write(String remotePath, boolean overwrite) throws IOException {
            EnumSet<SftpClient.OpenMode> modes = EnumSet.of(SftpClient.OpenMode.Write, SftpClient.OpenMode.Create);
            if (overwrite) {
                modes.add(SftpClient.OpenMode.Truncate);
            } else {
                modes.add(SftpClient.OpenMode.Exclusive);
            }
            return client.write(remotePath, modes);
        }
    }

}
