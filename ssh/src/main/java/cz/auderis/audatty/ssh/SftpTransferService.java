package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * SFTP browsing and transfer entry point.
 */
public interface SftpTransferService {

    List<SftpFileEntry> list(SshConnectionParameters parameters, String remoteDirectory) throws IOException;

    SftpTransferHandle download(
            SshConnectionParameters parameters,
            String remotePath,
            Path localPath,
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

}
