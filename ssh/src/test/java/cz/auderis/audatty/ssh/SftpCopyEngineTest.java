package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static cz.auderis.audatty.ssh.SftpCopyJob.Status;

class SftpCopyEngineTest {
    @TempDir Path root;

    @Test
    void cancelAfterOneFileLeavesOnlyThatFilePublished() throws Exception {
        Path source = Files.createDirectory(root.resolve("source")).toRealPath();
        Path destination = Files.createDirectory(root.resolve("destination")).toRealPath();
        Files.writeString(source.resolve("a.conf"), "one");
        Files.writeString(source.resolve("b.conf"), "two");
        var plan = plan(source, destination);
        var task = new SftpTransferTask();
        var outcome = new SftpCopyEngine(ignored -> new SftpFileSystem.Local())
                .copy(plan, Map.of(), () -> true, task, progress -> {
                    if (progress.completedItems() == 1) task.cancel();
                });
        assertThat(outcome.items()).extracting(SftpCopyJob.ItemResult::status)
                .containsExactly(Status.COPIED, Status.CANCELLED);
        assertThat(destination.resolve("a.conf")).hasContent("one");
        try (var entries = Files.list(destination)) {
            assertThat(entries.toList()).containsExactly(destination.resolve("a.conf"));
        }
    }

    @Test
    void requiresReviewWhenComparedContentChangesAtSameSizeAndTimestamp() throws Exception {
        Path source = Files.createDirectory(root.resolve("source")).toRealPath();
        Path destination = Files.createDirectory(root.resolve("destination")).toRealPath();
        Files.writeString(source.resolve("conf"), "new");
        Path target = Files.writeString(destination.resolve("conf"), "old");
        var plan = plan(source, destination);
        var planner = new SftpCopyPlanner(ignored -> new SftpFileSystem.Local());
        int item = plan.items().getFirst().id();
        var proof = planner.compareCopyItem(plan, item).proof();
        var modified = Files.getLastModifiedTime(target);
        Files.writeString(target, "edit".substring(0, 3));
        Files.setLastModifiedTime(target, modified);
        var result = new SftpCopyEngine(ignored -> new SftpFileSystem.Local()).copy(plan,
                Map.of(item, new SftpCopyJob.Approval(SftpCopyJob.Decision.REPLACE, proof)),
                () -> true, new SftpTransferTask(), ignored -> {});
        assertThat(result.items().getFirst().status()).isEqualTo(Status.REVIEW_REQUIRED);
        assertThat(target).hasContent("edi");
    }

    @Test
    void keepsConcurrentCreationWhenPublishingKeepBoth() throws Exception {
        Path source = Files.createDirectory(root.resolve("source")).toRealPath();
        Path destination = Files.createDirectory(root.resolve("destination")).toRealPath();
        Files.writeString(source.resolve("config.ini"), "new");
        Files.writeString(destination.resolve("config.ini"), "old");
        var plan = plan(source, destination);
        var created = new AtomicBoolean();
        var result = new SftpCopyEngine(ignored -> new SftpFileSystem.Local()).copy(plan,
                Map.of(plan.items().getFirst().id(), new SftpCopyJob.Approval(SftpCopyJob.Decision.KEEP_BOTH, null)),
                () -> true, new SftpTransferTask(), progress -> {
                    if (progress.transferredBytes() > 0 && created.compareAndSet(false, true)) {
                        try {
                            Files.writeString(destination.resolve("config (copy).ini"), "concurrent");
                        } catch (java.io.IOException failure) {
                            throw new java.io.UncheckedIOException(failure);
                        }
                    }
                });
        assertThat(destination.resolve("config.ini")).hasContent("old");
        assertThat(destination.resolve("config (copy).ini")).hasContent("concurrent");
        assertThat(result.items().getFirst().status()).isNotEqualTo(Status.COPIED);
    }

    private static SftpCopyPlan plan(Path source, Path destination) throws Exception {
        var from = new SftpLocation(new SftpEndpoint.Local(), source.toString());
        var to = new SftpLocation(new SftpEndpoint.Local(), destination.toString());
        return new SftpCopyPlanner(ignored -> new SftpFileSystem.Local())
                .prepareCopy(from, SftpLocalListing.read(from).entries(), to);
    }
}
