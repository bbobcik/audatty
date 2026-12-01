package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static cz.auderis.audatty.ssh.SftpFileEntry.Kind.*;
import static cz.auderis.audatty.ssh.SftpFileOperation.Status.*;
import static org.assertj.core.api.Assertions.assertThat;

class SftpFileOperationsTest {
    private static final SftpLocation ROOT = new SftpLocation(new SftpEndpoint.Remote(
            new SshConnectionParameters("fixture.test", 22, "user", new SshAuthentication.Password(new char[0]))), "/");

    @ParameterizedTest
    @EnumSource(Change.class)
    void shouldRefuseUnreviewedMutation(Change change) throws Exception {
        var files = new Files();
        files.add("/", DIRECTORY);
        files.add("/tree", DIRECTORY);
        files.add("/tree/source", REGULAR);
        var current = new AtomicBoolean(true);
        var operations = new SftpFileOperations(ignored -> files);
        boolean rename = change == Change.OCCUPIED || change == Change.UNSUPPORTED;
        var kind = rename ? SftpFileOperation.Kind.RENAME : SftpFileOperation.Kind.DELETE;
        var plan = operations.prepare(new SftpFileOperation.Request(kind, ROOT,
                List.of(files.entry("/tree")), rename ? "target" : null, !rename), current::get);
        switch (change) {
            case STALE -> current.set(false);
            case SYMLINK -> files.add("/tree", SYMLINK);
            case OCCUPIED -> files.add("/target", REGULAR);
            case UNREVIEWED_CHILD -> files.add("/tree/introduced", REGULAR);
            case UNSUPPORTED -> files.supportsRename = false;
        }

        var result = operations.perform(plan, current::get);

        assertThat(result.items()).anyMatch(item -> item.status() == FAILED);
        assertThat(files.mutations).isZero();
        assertThat(files.entries).containsKey("/tree/source");
        if (change == Change.OCCUPIED) assertThat(files.entries).containsKey("/target");
        if (change == Change.UNREVIEWED_CHILD) assertThat(files.entries).containsKey("/tree/introduced");
    }

    @Test
    void shouldReportUnknownWithoutRetryAfterLostAcknowledgement() throws Exception {
        var files = new Files();
        files.add("/", DIRECTORY);
        files.add("/first", REGULAR);
        files.add("/second", REGULAR);
        var operations = new SftpFileOperations(ignored -> files);
        var plan = operations.prepare(new SftpFileOperation.Request(SftpFileOperation.Kind.DELETE, ROOT,
                List.of(files.entry("/first"), files.entry("/second")), null, false), () -> true);
        files.loseAcknowledgement = true;

        var result = operations.perform(plan, () -> true);

        assertThat(result.items()).extracting(SftpFileOperation.ItemResult::status).containsExactly(UNKNOWN, UNATTEMPTED);
        assertThat(files.mutations).isEqualTo(1);
        assertThat(files.entries).containsKey("/second");
    }

    @Test
    void shouldKeepAnEmptyDirectoryReplacedAfterEarlierDeletion() throws Exception {
        var files = new Files();
        files.add("/", DIRECTORY);
        files.add("/first", REGULAR);
        files.add("/second", DIRECTORY);
        var operations = new SftpFileOperations(ignored -> files);
        var plan = operations.prepare(new SftpFileOperation.Request(SftpFileOperation.Kind.DELETE, ROOT,
                List.of(files.entry("/first"), files.entry("/second")), null, false), () -> true);
        files.afterRemove = () -> files.modified.put("/second", Instant.EPOCH.plusSeconds(5));

        var result = operations.perform(plan, () -> true);

        assertThat(result.items()).extracting(SftpFileOperation.ItemResult::status).containsExactly(COMPLETED, FAILED);
        assertThat(files.mutations).isEqualTo(1);
        assertThat(files.entries).containsKey("/second");
    }

    @Test
    void shouldRenameNonPortableRemoteFile() throws Exception {
        var files = new Files();
        files.add("/", DIRECTORY);
        files.add("/report:2026.txt", REGULAR);
        var operations = new SftpFileOperations(ignored -> files);

        var plan = operations.prepare(new SftpFileOperation.Request(SftpFileOperation.Kind.RENAME, ROOT,
                List.of(files.entry("/report:2026.txt")), "report-2026.txt", false), () -> true);

        assertThat(operations.perform(plan, () -> true).completed()).isEqualTo(1);
        assertThat(files.entries).containsKey("/report-2026.txt").doesNotContainKey("/report:2026.txt");
    }

    enum Change { STALE, SYMLINK, OCCUPIED, UNSUPPORTED, UNREVIEWED_CHILD }

    private static final class Files implements SftpFileSystem {
        final Map<String, SftpFileEntry.Kind> entries = new LinkedHashMap<>();
        final Map<String, Instant> modified = new LinkedHashMap<>();
        Runnable afterRemove = () -> {};
        boolean supportsRename = true;
        boolean loseAcknowledgement;
        int mutations;
        void add(String path, SftpFileEntry.Kind kind) { entries.put(path, kind); }
        SftpFileEntry entry(String path) { return new SftpFileEntry(name(path), path, entries.get(path), 0, Instant.EPOCH, null); }
        @Override public List<SftpFileEntry> list(String dir) {
            return entries.keySet().stream().filter(path -> !path.equals(dir) && parent(path).equals(dir)).map(this::entry).toList();
        }
        @Override public SftpCopyPlan.Version stat(String path) {
            return entries.containsKey(path)
                    ? new SftpCopyPlan.Version(entries.get(path), 0, modified.getOrDefault(path, Instant.EPOCH), null, null) : null;
        }
        @Override public InputStream openRead(String path) { throw new UnsupportedOperationException(); }
        @Override public String child(String dir, String name) throws IOException {
            SftpFileSystem.checkLeaf(name);
            return (dir.equals("/") ? dir : dir + "/") + name;
        }
        @Override public String parent(String path) { return path.substring(0, Math.max(1, path.lastIndexOf('/'))); }
        @Override public String name(String path) { return path.substring(path.lastIndexOf('/') + 1); }
        @Override public void checkDirectory(String dir) throws IOException {
            if (entries.get(dir) != DIRECTORY) throw new IOException("Unexpected parent");
        }
        @Override public SftpCopyPlan.AccessPolicy accessPolicy(String dir) { return SftpCopyPlan.AccessPolicy.POSIX; }
        @Override public boolean sameNamespace(SftpFileSystem other) { return this == other; }
        @Override public void createDirectory(String path) { mutations++; add(path, DIRECTORY); }
        @Override public boolean supportsNoReplaceRename() { return supportsRename; }
        @Override public void renameNoReplace(String source, String destination) { mutations++; entries.put(destination, entries.remove(source)); }
        @Override public void remove(String path, SftpFileEntry.Kind kind) throws IOException {
            mutations++;
            entries.remove(path);
            afterRemove.run();
            if (loseAcknowledgement) throw new IOException("Fixture lost acknowledgement");
        }
        @Override public SftpStagedFile stage(String target, boolean replace) { throw new UnsupportedOperationException(); }
    }
}
