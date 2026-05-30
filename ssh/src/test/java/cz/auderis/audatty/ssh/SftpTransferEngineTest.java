package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides sftp transfer engine test behavior for SSH transport code.
 */

class SftpTransferEngineTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldDownloadRemoteFileWithProgress() throws Exception {
        // Given
        SftpTransferEngine engine = new SftpTransferEngine();
        FakeRemoteFiles remote = new FakeRemoteFiles("abc".getBytes());
        RecordingListener listener = new RecordingListener();
        Path target = tempDir.resolve("download.txt");

        // When
        engine.download(remote, "/remote/file.txt", target, false, new AtomicBoolean(false), listener);

        // Then
        assertThat(target).hasContent("abc");
        assertThat(listener.progress)
                .extracting(SftpTransferProgress::transferredBytes)
                .containsExactly(0L, 3L);
    }

    /**
     * Coordinates the should upload local file with progress helper behavior for the surrounding workflow.
     */
    @Test
    void shouldUploadLocalFileWithProgress() throws Exception {
        // Given
        SftpTransferEngine engine = new SftpTransferEngine();
        FakeRemoteFiles remote = new FakeRemoteFiles(new byte[0]);
        RecordingListener listener = new RecordingListener();
        Path source = tempDir.resolve("upload.txt");
        java.nio.file.Files.writeString(source, "payload");

        // When
        engine.upload(remote, source, "/remote/upload.txt", true, new AtomicBoolean(false), listener);

        // Then
        assertThat(remote.written.toString()).isEqualTo("payload");
        assertThat(listener.progress.getLast()
                                    .transferredBytes()).isEqualTo(7L);
    }

    /**
     * Coordinates the should reject overwrite when target exists helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRejectOverwriteWhenTargetExists() {
        // Given
        SftpTransferEngine engine = new SftpTransferEngine();
        FakeRemoteFiles remote = new FakeRemoteFiles(new byte[0]);

        // When / Then
        assertThatThrownBy(() -> engine.upload(remote, tempDir.resolve("missing.txt"), "/remote/upload.txt", false, new AtomicBoolean(false), new RecordingListener()))
                .isInstanceOf(java.nio.file.FileAlreadyExistsException.class);
    }

    /**
     * Provides recording listener behavior for SSH transport code.
     */
    private static final class RecordingListener implements SftpTransferListener {

        private final List<SftpTransferProgress> progress = new ArrayList<>();

        /**
         * {@inheritDoc}
         */
        @Override
        public void onProgress(SftpTransferProgress progress) {
            this.progress.add(progress);
        }
    }

    /**
     * Provides fake remote files behavior for the surrounding package.
     */
    private static final class FakeRemoteFiles implements SftpTransferEngine.RemoteFiles {

        private final byte[] content;
        private final ByteArrayOutputStream written = new ByteArrayOutputStream();

        private FakeRemoteFiles(byte[] content) {
            this.content = content;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean exists(String remotePath) {
            return true;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public long size(String remotePath) {
            return content.length;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public InputStream read(String remotePath) {
            return new ByteArrayInputStream(content);
        }

        @Override
        public OutputStream write(String remotePath, boolean overwrite) throws IOException {
            return written;
        }
    }

}
