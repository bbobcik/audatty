package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * SFTP browsing and transfer entry point.
 *
 * <p>Implementations open transport resources independently from the shell
 * session so file-transfer lifecycle does not control terminal lifecycle.</p>
 */
public interface SftpTransferService {

    List<SftpFileEntry> list(SshConnectionParameters parameters, String remoteDirectory) throws IOException;

    record ProtocolDetails(int version, List<String> advertisedExtensions) {
        public ProtocolDetails {
            advertisedExtensions = advertisedExtensions.stream().filter(SshProtocolDetails::isProtocolToken)
                    .distinct().sorted().limit(64).toList();
        }
    }

    record DirectoryListing(SftpLocation directory, List<SftpFileEntry> entries,
                            java.util.Optional<ProtocolDetails> protocolDetails) {
        public DirectoryListing(SftpLocation directory, List<SftpFileEntry> entries) {
            this(directory, entries, java.util.Optional.empty());
        }

        public DirectoryListing {
            entries = List.copyOf(entries);
        }
    }

    default DirectoryListing listDirectory(SftpLocation requested) throws IOException {
        if (requested.endpoint() instanceof SftpEndpoint.Remote remote) {
            return new DirectoryListing(requested, list(remote.parameters(), requested.path()));
        }
        return SftpLocalListing.read(requested);
    }

    default SftpCopyPlan prepareCopy(SftpLocation source, List<SftpFileEntry> selected, SftpLocation destination)
            throws IOException {
        throw new IOException("Copy preparation is unavailable");
    }

    default SftpFileOperation.Plan prepareFileOperation(SftpFileOperation.Request request, BooleanSupplier current) throws IOException {
        throw new UnsupportedOperationException();
    }

    default SftpFileOperation.Result performFileOperation(SftpFileOperation.Plan plan, BooleanSupplier current) throws IOException {
        throw new UnsupportedOperationException();
    }

    default SftpTextPreview.Result previewText(SftpLocation file, SftpFileEntry expected, BooleanSupplier current) throws IOException {
        throw new UnsupportedOperationException();
    }

    default SftpCopyPlan.Comparison compareCopyItem(SftpCopyPlan plan, int itemId) throws IOException {
        throw new IOException("Copy comparison is unavailable");
    }

    default SftpCopyPlan prepareRetry(SftpCopyPlan plan, Set<Integer> incompleteIds) throws IOException {
        throw new IOException("Copy retry is unavailable");
    }

    default SftpCopyJob startCopy(SftpCopyPlan plan, Map<Integer, SftpCopyJob.Approval> approvals,
                                 BooleanSupplier endpointsCurrent, Consumer<SftpCopyJob.Progress> progress) {
        throw new UnsupportedOperationException("Copy execution is unavailable");
    }

    /** Stages bytes inside an existing directory and publishes them for a validated filename. */
    SftpTransferHandle download(
            SshConnectionParameters parameters,
            String remotePath,
            Path localDirectory,
            String localName,
            boolean overwrite,
            SftpTransferListener listener
    );

    SftpTransferHandle upload(
            SshConnectionParameters parameters,
            Path localPath,
            String remotePath,
            boolean overwrite,
            SftpTransferListener listener
    );

    boolean hasActiveOperations();

    /** Cancels owned SFTP operations and completes after their cleanup and callbacks finish. */
    CompletionStage<Void> closeAsync();

}
