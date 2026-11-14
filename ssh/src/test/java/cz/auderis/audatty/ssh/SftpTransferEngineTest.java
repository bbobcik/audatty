package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class SftpTransferEngineTest {
    private static final String REMOTE = "/remote/file.txt";
    private static final String NAME = "download.txt";
    private final SftpTransferEngine engine = new SftpTransferEngine();

    @TempDir
    Path tempDir;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void downloadsAndPublishesCompletedBytes(boolean overwrite) throws Exception {
        Path target = tempDir.resolve(NAME);
        if (overwrite) {
            Files.writeString(target, "original");
        }
        List<Long> progress = new ArrayList<>();
        engine.download(FakeRemoteFiles::new, REMOTE, tempDir, NAME, overwrite, new SftpTransferTask(), update -> {
            progress.add(update.transferredBytes());
            if (overwrite) {
                assertThat(target).hasContent("original");
            } else {
                assertThat(target).doesNotExist();
            }
        });

        assertThat(target).hasContent("new");
        assertThat(progress).containsExactly(0L, 3L);
        assertDirectoryContainsOnly(tempDir, target);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void keepsDestinationUnchangedOnCancellation(boolean targetExists) throws Exception {
        Path target = tempDir.resolve(NAME);
        if (targetExists) {
            Files.writeString(target, "original");
        }
        var task = new SftpTransferTask();
        assertThatThrownBy(() -> engine.download(FakeRemoteFiles::new, REMOTE, tempDir, NAME, true, task, update -> {
            if (update.transferredBytes() > 0) {
                task.cancel();
            }
        })).isInstanceOf(CancellationException.class);

        if (targetExists) {
            assertThat(target).hasContent("original");
            assertDirectoryContainsOnly(tempDir, target);
        } else {
            assertThat(target).doesNotExist();
            assertDirectoryContainsOnly(tempDir);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"read", "input close", "connection close", "size"})
    void keepsExistingFileOnFailure(String failurePoint) throws Exception {
        Path target = Files.writeString(tempDir.resolve(NAME), "original");
        assertThatThrownBy(() -> engine.download(() -> new FakeRemoteFiles(failurePoint, null), REMOTE, tempDir, NAME, true,
                new SftpTransferTask(), _ -> {})).isInstanceOf(IOException.class);

        assertThat(target).hasContent("original");
        assertDirectoryContainsOnly(tempDir, target);
    }

    @Test
    void concurrentCreationIsPreservedWithOverwriteDisabled() throws Exception {
        Path target = tempDir.resolve(NAME);
        assertThatThrownBy(() -> engine.download(
                () -> new FakeRemoteFiles("", () -> Files.writeString(target, "concurrent")),
                REMOTE, tempDir, NAME, false, new SftpTransferTask(), _ -> {}))
                .isInstanceOf(FileAlreadyExistsException.class);
        assertThat(target).hasContent("concurrent");
        assertDirectoryContainsOnly(tempDir, target);
    }

    @Test
    void replacingAHardLinkPreservesTheOtherName() throws Exception {
        Path original = Files.writeString(tempDir.resolve("original.txt"), "original");
        Path target = Files.createLink(tempDir.resolve(NAME), original);
        engine.download(FakeRemoteFiles::new, REMOTE, tempDir, NAME, true, new SftpTransferTask(), _ -> {});

        assertThat(target).hasContent("new");
        assertThat(original).hasContent("original");
        assertDirectoryContainsOnly(tempDir, original, target);
    }

    @Test
    void rejectsFilesystemWithoutStableIdentity() throws Exception {
        try (var zip = FileSystems.newFileSystem(tempDir.resolve("fixture.zip"), Map.of("create", "true"))) {
            Path directory = zip.getPath("/");
            assertThatThrownBy(() -> engine.download(() -> {
                throw new AssertionError("Remote connection opened for an unsupported filesystem");
            }, REMOTE, directory, NAME, false, new SftpTransferTask(), _ -> {})).isInstanceOf(IOException.class);
            assertDirectoryContainsOnly(directory);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", ".", "..", "nested/name", "nested\\name", "/rooted", "D:name", "name:stream",
            "name.", "name ", "NUL.txt", "COM1.txt", "LPT²", "con .txt", "CONIN$", "file?", "control\tname"})
    void rejectsInvalidFilenameBeforeOpeningRemoteConnection(String name) throws Exception {
        assertThatThrownBy(() -> engine.download(() -> {
            throw new AssertionError("Remote connection opened for an invalid name");
        }, REMOTE, tempDir, name, true, new SftpTransferTask(), _ -> {})).isInstanceOf(IOException.class);
        assertDirectoryContainsOnly(tempDir);
    }

    @ParameterizedTest
    @CsvSource({"false, false", "false, true", "true, false", "true, true"})
    void preservesAnExistingDestinationLink(boolean overwrite, boolean targetExists) throws Exception {
        Path original = tempDir.resolve("original.txt");
        if (targetExists) {
            Files.writeString(original, "original");
        }
        Path target = tempDir.resolve(NAME);
        try {
            Files.createSymbolicLink(target, original);
        } catch (UnsupportedOperationException | IOException unavailable) {
            assumeTrue(false, () -> "Filesystem cannot create fixture symlink: " + unavailable.getMessage());
        }
        assertThatThrownBy(() -> engine.download(FakeRemoteFiles::new, REMOTE, tempDir, NAME, overwrite,
                new SftpTransferTask(), _ -> {})).isInstanceOf(IOException.class);
        assertThat(target).isSymbolicLink();
        if (targetExists) {
            assertThat(original).hasContent("original");
            assertDirectoryContainsOnly(tempDir, original, target);
        } else {
            assertThat(original).doesNotExist();
            assertDirectoryContainsOnly(tempDir, target);
        }
    }

    @Test
    void resolvesOperatorSelectedDirectoryAlias() throws Exception {
        Path selected = Files.createDirectory(tempDir.resolve("selected"));
        Path alias = tempDir.resolve("alias");
        try {
            Files.createSymbolicLink(alias, selected);
        } catch (UnsupportedOperationException | IOException unavailable) {
            assumeTrue(false, () -> "Filesystem cannot create fixture symlink: " + unavailable.getMessage());
        }
        engine.download(FakeRemoteFiles::new, REMOTE, alias, NAME, false, new SftpTransferTask(), _ -> {});
        assertThat(selected.resolve(NAME)).hasContent("new");
        assertDirectoryContainsOnly(selected, selected.resolve(NAME));
    }

    @Test
    void rejectsAReplacedDirectoryAndPreservesReplacementFiles() throws Exception {
        Path selected = Files.createDirectory(tempDir.resolve("selected"));
        Path moved = tempDir.resolve("moved");
        Path replacement = Files.createDirectory(tempDir.resolve("replacement"));
        Files.writeString(replacement.resolve(NAME), "replacement");
        assertThatThrownBy(() -> engine.download(() -> new FakeRemoteFiles("", () -> {
            Files.move(selected, moved);
            Files.move(replacement, selected);
        }), REMOTE, selected, NAME, true, new SftpTransferTask(), _ -> {}))
                .isInstanceOf(IOException.class);
        assertThat(selected.resolve(NAME)).hasContent("replacement");
        assertDirectoryContainsOnly(selected, selected.resolve(NAME));
        assertThat(moved).isDirectory();
        assertThat(moved.resolve(NAME)).doesNotExist();
        try (var directory = Files.newDirectoryStream(moved)) {
            if (directory instanceof java.nio.file.SecureDirectoryStream<Path>) {
                assertDirectoryContainsOnly(moved);
            }
        }
    }

    @Test
    void uploadsLocalFileWithProgress() throws Exception {
        var remote = new FakeRemoteFiles();
        Path source = Files.writeString(tempDir.resolve("upload.txt"), "payload");
        List<Long> progress = new ArrayList<>();
        engine.upload(() -> remote, source, REMOTE, true, new SftpTransferTask(),
                update -> progress.add(update.transferredBytes()));

        assertThat(remote.written.toString()).isEqualTo("payload");
        assertThat(progress).containsExactly(0L, 7L);
    }

    @Test
    void rejectsUploadOverwriteWhenTargetExists() {
        assertThatThrownBy(() -> engine.upload(FakeRemoteFiles::new, tempDir.resolve("missing.txt"), REMOTE, false,
                new SftpTransferTask(), _ -> {})).isInstanceOf(FileAlreadyExistsException.class);
    }

    private static void assertDirectoryContainsOnly(Path directory, Path... expected) throws IOException {
        try (var files = Files.list(directory)) {
            assertThat(files.toList()).containsExactlyInAnyOrder(expected);
        }
    }

    private static final class FakeRemoteFiles implements SftpTransferEngine.RemoteFiles {
        private final String failurePoint;
        private final SftpTransferTask.IoAction closeAction;
        private final ByteArrayOutputStream written = new ByteArrayOutputStream();

        private FakeRemoteFiles() {
            this("", null);
        }

        private FakeRemoteFiles(String failurePoint, SftpTransferTask.IoAction closeAction) {
            this.failurePoint = failurePoint;
            this.closeAction = closeAction;
        }

        @Override
        public boolean exists(String remotePath) {
            return true;
        }

        @Override
        public long size(String remotePath) {
            return failurePoint.equals("size") ? 4 : 3;
        }

        @Override
        public InputStream read(String remotePath) {
            var bytes = new ByteArrayInputStream(new byte[] {'n', 'e', 'w'});
            return new InputStream() {
                @Override
                public int read() throws IOException {
                    int next = bytes.read();
                    if (next < 0 && failurePoint.equals("read")) {
                        throw new IOException("Remote read failed");
                    }
                    return next;
                }

                @Override
                public void close() throws IOException {
                    if (failurePoint.equals("input close")) {
                        throw new IOException("Remote stream close failed");
                    }
                }
            };
        }

        @Override
        public OutputStream write(String remotePath, boolean overwrite) {
            return written;
        }

        @Override
        public void close() throws IOException {
            if (failurePoint.equals("connection close")) {
                throw new IOException("Remote connection close failed");
            }
            if (closeAction != null) {
                closeAction.run();
            }
        }
    }
}
