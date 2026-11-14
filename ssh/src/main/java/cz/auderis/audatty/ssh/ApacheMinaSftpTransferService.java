package cz.auderis.audatty.ssh;

import com.google.inject.Inject;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.session.ClientSession;
import org.apache.sshd.sftp.client.SftpClient;
import org.apache.sshd.sftp.client.SftpClientFactory;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Apache MINA backed SFTP transfer service.
 */
@Slf4j
public final class ApacheMinaSftpTransferService implements SftpTransferService {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration AUTH_TIMEOUT = Duration.ofSeconds(15);

    private final SshClientFactory clientFactory;
    private final HostKeyPolicy hostKeyPolicy;
    private final SftpTransferEngine transferEngine;
    private final ExecutorService transferExecutor;
    private final Set<SftpTransferTask> active = new HashSet<>();
    private final CompletableFuture<Void> closed = new CompletableFuture<>();
    private boolean closing;

    /**
     * Creates an SFTP service that preserves normal SSH authentication and host-key policy.
     */
    @Inject
    public ApacheMinaSftpTransferService(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy) {
        this.clientFactory = clientFactory;
        this.hostKeyPolicy = hostKeyPolicy;
        this.transferEngine = new SftpTransferEngine();
        this.transferExecutor = Executors.newThreadPerTaskExecutor(Thread.ofVirtual()
                                                                         .name("audatty-sftp-", 0)
                                                                         .factory());
    }

    @Override
    public List<SftpFileEntry> list(SshConnectionParameters parameters, String remoteDirectory) throws IOException {
        var task = new SftpTransferTask();
        synchronized (this) {
            if (closing) {
                throw new IOException("SFTP service is closing");
            }
            active.add(task);
        }
        try {
            return task.interruptible(() -> listDirectory(parameters, remoteDirectory));
        } finally {
            finished(task);
        }
    }

    private List<SftpFileEntry> listDirectory(SshConnectionParameters parameters, String remoteDirectory) throws IOException {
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
            SshSessionAuthentication.configure(client, parameters.authentication());
            client.start();
            log.trace("SFTP SSH client started");
            ClientSession session = client.connect(parameters.username(), parameters.host(), parameters.port())
                                          .verify(CONNECT_TIMEOUT)
                                          .getSession();
            log.info("SFTP transport connected host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
            SshSessionAuthentication.authenticate(session, parameters.authentication(), AUTH_TIMEOUT,
                    SshSessionAuthentication.Purpose.SFTP);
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

    @Override
    public SftpTransferHandle download(
            SshConnectionParameters parameters,
            String remotePath,
            Path localDirectory,
            String localName,
            boolean overwrite,
            SftpTransferListener listener
    ) {
        return submit(listener, (task, progress) -> transferEngine.download(
                () -> openRemoteFiles(parameters), remotePath, localDirectory, localName, overwrite, task, progress));
    }

    @Override
    public SftpTransferHandle upload(
            SshConnectionParameters parameters,
            Path localPath,
            String remotePath,
            boolean overwrite,
            SftpTransferListener listener
    ) {
        return submit(listener, (task, progress) -> transferEngine.upload(
                () -> openRemoteFiles(parameters), localPath, remotePath, overwrite, task, progress));
    }

    private SftpTransferEngine.RemoteFiles openRemoteFiles(SshConnectionParameters parameters) throws IOException {
        return new MinaRemoteFiles(connect(parameters));
    }

    private synchronized SftpTransferHandle submit(SftpTransferListener listener, TransferWork work) {
        if (closing) {
            throw new RejectedExecutionException("SFTP service is closing");
        }
        var task = new SftpTransferTask();
        active.add(task);
        transferExecutor.execute(() -> {
            try {
                runTransfer(task, listener, work);
            } finally {
                finished(task);
            }
        });
        return task;
    }

    private void runTransfer(SftpTransferTask task, SftpTransferListener listener, TransferWork work) {
        Exception failure = null;
        try {
            work.run(task, listener);
        } catch (Exception exception) {
            failure = exception;
        }
        // Cleanup runs before a terminal event, and callbacks run without the cancellation interrupt.
        Thread.interrupted();
        if (failure == null) {
            listener.onCompleted();
        } else if (task.cancelled() && !containsCleanupFailure(failure)) {
            listener.onCancelled();
        } else {
            log.warn("SFTP transfer failed type={}", failure.getClass().getSimpleName(), failure);
            listener.onFailed(failure);
        }
    }

    private static boolean containsCleanupFailure(Exception failure) {
        return failure.getSuppressed().length != 0 || failure instanceof StagedSftpDownload.CleanupException;
    }

    @Override
    public synchronized boolean hasActiveOperations() {
        return !active.isEmpty();
    }

    @Override
    public synchronized CompletionStage<Void> closeAsync() {
        if (!closing) {
            closing = true;
            active.forEach(SftpTransferTask::cancel);
            transferExecutor.shutdown();
        }
        if (active.isEmpty()) {
            closed.complete(null);
        }
        return closed.minimalCompletionStage();
    }

    private void finished(SftpTransferTask task) {
        synchronized (this) {
            active.remove(task);
            if (closing && active.isEmpty()) {
                closed.complete(null);
            }
        }
    }

    @FunctionalInterface
    private interface TransferWork {
        void run(SftpTransferTask task, SftpTransferListener progress) throws IOException;
    }

    private record ConnectedSftp(SshClient client, ClientSession session, SftpClient sftp) implements AutoCloseable {

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException {
            try (session; sftp) {
                // Close the subsystem before its transport.
            } finally {
                client.stop();
                log.debug("SFTP connection closed");
            }
        }
    }

    /**
     * Provides mina remote files behavior for the surrounding package.
     */
    private record MinaRemoteFiles(ConnectedSftp connection) implements SftpTransferEngine.RemoteFiles {

        @Override
        public void close() throws IOException {
            connection.close();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean exists(String remotePath) throws IOException {
            try {
                connection.sftp().stat(remotePath);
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
            return connection.sftp().stat(remotePath)
                         .getSize();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public InputStream read(String remotePath) throws IOException {
            return connection.sftp().read(remotePath);
        }

        @Override
        public OutputStream write(String remotePath, boolean overwrite) throws IOException {
            EnumSet<SftpClient.OpenMode> modes = EnumSet.of(SftpClient.OpenMode.Write, SftpClient.OpenMode.Create);
            if (overwrite) {
                modes.add(SftpClient.OpenMode.Truncate);
            } else {
                modes.add(SftpClient.OpenMode.Exclusive);
            }
            return connection.sftp().write(remotePath, modes);
        }
    }

}
