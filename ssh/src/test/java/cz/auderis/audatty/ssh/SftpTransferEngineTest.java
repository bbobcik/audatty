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
        assertThat(listener.progress.getLast().transferredBytes()).isEqualTo(7L);
    }

    @Test
    void shouldRejectOverwriteWhenTargetExists() {
        // Given
        SftpTransferEngine engine = new SftpTransferEngine();
        FakeRemoteFiles remote = new FakeRemoteFiles(new byte[0]);

        // When / Then
        assertThatThrownBy(() -> engine.upload(remote, tempDir.resolve("missing.txt"), "/remote/upload.txt", false, new AtomicBoolean(false), new RecordingListener()))
                .isInstanceOf(java.nio.file.FileAlreadyExistsException.class);
    }

    private static final class RecordingListener implements SftpTransferListener {

        private final List<SftpTransferProgress> progress = new ArrayList<>();

        @Override
        public void onProgress(SftpTransferProgress progress) {
            this.progress.add(progress);
        }
    }

    private static final class FakeRemoteFiles implements SftpTransferEngine.RemoteFiles {

        private final byte[] content;
        private final ByteArrayOutputStream written = new ByteArrayOutputStream();

        private FakeRemoteFiles(byte[] content) {
            this.content = content;
        }

        @Override
        public boolean exists(String remotePath) {
            return true;
        }

        @Override
        public long size(String remotePath) {
            return content.length;
        }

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
