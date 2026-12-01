package cz.auderis.audatty.ssh;

import com.google.inject.Inject;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.sftp.client.SftpClient;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Apache MINA backed SFTP transfer service.
 */
@Slf4j
public final class ApacheMinaSftpTransferService implements SftpTransferService {

    private final ApacheMinaSshConnectionSetup connections;
    private final SftpTransferEngine transferEngine;
    private final SftpCopyPlanner copyPlanner;
    private final SftpCopyEngine copyEngine;
    private final SftpFileOperations fileOperations;
    private final SftpTextPreview textPreview;
    private final ExecutorService transferExecutor;
    private final Set<SftpTransferTask> active = new HashSet<>();
    private final CompletableFuture<Void> closed = new CompletableFuture<>();
    private boolean closing;

    /**
     * Creates an SFTP service that preserves normal SSH authentication and host-key policy.
     */
    @Inject
    public ApacheMinaSftpTransferService(SshClientFactory clientFactory, HostKeyPolicy hostKeyPolicy) {
        this.connections = new ApacheMinaSshConnectionSetup(clientFactory, hostKeyPolicy);
        this.transferEngine = new SftpTransferEngine();
        this.copyPlanner = new SftpCopyPlanner(this::openCopyFiles);
        this.copyEngine = new SftpCopyEngine(this::openCopyFiles);
        this.fileOperations = new SftpFileOperations(this::openCopyFiles);
        this.textPreview = new SftpTextPreview(this::openCopyFiles);
        this.transferExecutor = Executors.newThreadPerTaskExecutor(Thread.ofVirtual()
                                                                         .name("audatty-sftp-", 0)
                                                                         .factory());
    }

    @Override
    public List<SftpFileEntry> list(SshConnectionParameters parameters, String remoteDirectory) throws IOException {
        return listTracked(new SftpLocation(new SftpEndpoint.Remote(parameters), normalizeDirectory(remoteDirectory)), false)
                .entries();
    }

    @Override
    public DirectoryListing listDirectory(SftpLocation requested) throws IOException {
        return listTracked(requested, true);
    }

    private DirectoryListing listTracked(SftpLocation requested, boolean canonicalize) throws IOException {
        return readTracked(() -> requested.endpoint() instanceof SftpEndpoint.Remote remote
                ? listRemote(requested, remote, canonicalize) : SftpLocalListing.read(requested));
    }

    @Override
    public SftpCopyPlan prepareCopy(SftpLocation source, List<SftpFileEntry> selected, SftpLocation destination)
            throws IOException {
        return readTracked(() -> copyPlanner.prepareCopy(source, selected, destination));
    }

    @Override
    public SftpFileOperation.Plan prepareFileOperation(SftpFileOperation.Request request, BooleanSupplier current) throws IOException {
        return readTracked(() -> fileOperations.prepare(request, current));
    }

    @Override
    public SftpFileOperation.Result performFileOperation(SftpFileOperation.Plan plan, BooleanSupplier current) throws IOException {
        return readTracked(() -> fileOperations.perform(plan, current));
    }

    @Override
    public SftpTextPreview.Result previewText(SftpLocation file, SftpFileEntry expected, BooleanSupplier current) throws IOException {
        return readTracked(() -> textPreview.read(file, expected, current));
    }

    @Override
    public SftpCopyPlan.Comparison compareCopyItem(SftpCopyPlan plan, int itemId) throws IOException {
        return readTracked(() -> copyPlanner.compareCopyItem(plan, itemId));
    }

    @Override
    public SftpCopyPlan prepareRetry(SftpCopyPlan plan, Set<Integer> incompleteIds) throws IOException {
        return readTracked(() -> copyPlanner.prepareRetry(plan, incompleteIds));
    }

    @Override
    public synchronized SftpCopyJob startCopy(SftpCopyPlan plan, Map<Integer, SftpCopyJob.Approval> approvals,
                                             BooleanSupplier endpointsCurrent, Consumer<SftpCopyJob.Progress> progress) {
        if (closing) throw new RejectedExecutionException("SFTP service is closing");
        var choices = Map.copyOf(approvals);
        var task = new SftpTransferTask();
        var result = new CompletableFuture<SftpCopyJob.Result>();
        active.add(task);
        transferExecutor.execute(() -> {
            try {
                result.complete(copyEngine.copy(plan, choices, endpointsCurrent, task, progress));
            } catch (RuntimeException failure) {
                result.completeExceptionally(failure);
            } finally {
                finished(task);
            }
        });
        return new SftpCopyJob(task, result);
    }

    private SftpFileSystem openCopyFiles(SftpEndpoint endpoint) throws IOException {
        if (endpoint instanceof SftpEndpoint.Remote remote) {
            return new SftpFileSystem.Remote(connections.openSftp(remote));
        }
        return new SftpFileSystem.Local();
    }

    private <T> T readTracked(SftpTransferTask.IoSupplier<T> read) throws IOException {
        var task = new SftpTransferTask();
        synchronized (this) {
            if (closing) {
                throw new IOException("SFTP service is closing");
            }
            active.add(task);
        }
        try {
            return task.interruptible(read);
        } finally {
            finished(task);
        }
    }

    private DirectoryListing listRemote(SftpLocation requested, SftpEndpoint.Remote remote,
                                        boolean canonicalize) throws IOException {
        try (var connected = connections.openSftp(remote)) {
            String directory = normalizeDirectory(requested.path());
            if (canonicalize) directory = connected.channel().canonicalPath(directory);
            List<SftpFileEntry> entries = new ArrayList<>();
            for (SftpClient.DirEntry entry : connected.channel().readDir(directory)) {
                String name = entry.getFilename();
                if (".".equals(name) || "..".equals(name)) continue;
                entries.add(MinaSftpFileEntry.from(name, childPath(directory, name), entry.getAttributes(), connected.binding().account()));
            }
            entries.sort(SftpFileEntry.DIRECTORY_ORDER);
            var details = new ProtocolDetails(connected.channel().getVersion(),
                    new ArrayList<>(connected.channel().getServerExtensions().keySet()));
            return new DirectoryListing(new SftpLocation(requested.endpoint(), directory), entries, java.util.Optional.of(details));
        }
    }

    /**
     * Coordinates the normalize directory helper behavior for the surrounding workflow.
     */
    private static String normalizeDirectory(String remoteDirectory) {
        if (remoteDirectory == null || remoteDirectory.isBlank()) {
            return ".";
        }
        return remoteDirectory;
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
        return new MinaRemoteFiles(connections.openSftp(parameters));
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
        return failure.getSuppressed().length != 0 || failure instanceof StagedSftpDownload.CleanupException
                || failure instanceof SshConnectCleanupException;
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

    /**
     * Provides mina remote files behavior for the surrounding package.
     */
    private record MinaRemoteFiles(ApacheMinaSshConnectionSetup.ChannelLease<SftpClient> connection) implements SftpTransferEngine.RemoteFiles {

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
                connection.channel().stat(remotePath);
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
            return connection.channel().stat(remotePath)
                         .getSize();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public InputStream read(String remotePath) throws IOException {
            return connection.channel().read(remotePath);
        }

        @Override
        public OutputStream write(String remotePath, boolean overwrite) throws IOException {
            EnumSet<SftpClient.OpenMode> modes = EnumSet.of(SftpClient.OpenMode.Write, SftpClient.OpenMode.Create);
            if (overwrite) {
                modes.add(SftpClient.OpenMode.Truncate);
            } else {
                modes.add(SftpClient.OpenMode.Exclusive);
            }
            return connection.channel().write(remotePath, modes);
        }
    }

}
