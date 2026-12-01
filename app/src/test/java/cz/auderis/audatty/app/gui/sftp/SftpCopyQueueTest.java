package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.ssh.*;
import org.junit.jupiter.api.Test;

import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class SftpCopyQueueTest {
    @Test
    void switchingPanesCannotRetargetAQueuedCopy() throws Exception {
        var service = new Transfers();
        var queue = new SftpCopyQueue(service, Runnable::run, () -> {});
        var first = plan("/first");
        var second = plan("/remote-profile-2");
        SwingUtilities.invokeAndWait(() -> {
            queue.enqueue(first, Map.of(), () -> true);
            queue.enqueue(second, Map.of(), () -> true);
            assertThat(service.started).containsExactly(first);
            service.active.complete(new SftpCopyJob.Result(List.of()));
        });
        SwingUtilities.invokeAndWait(() -> assertThat(service.started).containsExactly(first, second));
    }

    @Test
    void cancelledJobsDrainOnWindowCloseAndShutdown() throws Exception {
        var service = new Transfers();
        var queue = new SftpCopyQueue(service, Runnable::run, () -> {});
        var closed = new CompletableFuture<Void>();
        SwingUtilities.invokeAndWait(() -> {
            queue.enqueue(plan("/first"), Map.of(), () -> true);
            queue.enqueue(plan("/second"), Map.of(), () -> true);
            queue.closeAsync().thenRun(() -> closed.complete(null));
            assertThat(service.cancelled).isTrue();
            assertThat(closed).isNotDone();
            service.active.complete(new SftpCopyJob.Result(List.of()));
        });
        SwingUtilities.invokeAndWait(() -> {
            assertThat(closed).isCompleted();
            assertThat(service.started).hasSize(1);
        });
    }

    @Test
    void shouldExcludeQueueWaitAndEdtDelay() throws Exception {
        var service = new Transfers();
        var clock = new AtomicLong();
        var events = new ArrayList<SftpCompletionNotice.Event>();
        var notices = new SftpCompletionNotice(clock::get, events::add);
        var queue = new SftpCopyQueue(service, Runnable::run, () -> {}, notices);
        SwingUtilities.invokeAndWait(() -> {
            queue.enqueue(plan("/first"), Map.of(), () -> true);
            queue.enqueue(plan("/second"), Map.of(), () -> true);
            service.active.complete(new SftpCopyJob.Result(List.of()));
            clock.set(Duration.ofSeconds(30).toNanos());
        });
        SwingUtilities.invokeAndWait(() -> {
            assertThat(service.started).hasSize(2);
            service.active.complete(new SftpCopyJob.Result(List.of()));
            clock.set(Duration.ofSeconds(60).toNanos());
        });
        SwingUtilities.invokeAndWait(() -> assertThat(events).isEmpty());
    }

    @Test
    void shouldExcludeEdtWorkBeforeTheStartedJobRefreshes() throws Exception {
        var service = new Transfers();
        var clock = new AtomicLong();
        var events = new ArrayList<SftpCompletionNotice.Event>();
        var notices = new SftpCompletionNotice(clock::get, events::add);
        var queue = new SftpCopyQueue(service, Runnable::run, () -> {}, notices);
        var target = new SftpCopyQueue.Target("source", "destination", () -> true, ignored -> {
            service.active.complete(new SftpCopyJob.Result(List.of()));
            clock.set(Duration.ofSeconds(30).toNanos());
        }, ignored -> {});

        SwingUtilities.invokeAndWait(() -> assertThat(queue.enqueue(plan("/short"), Map.of(), target)).isPositive());

        SwingUtilities.invokeAndWait(() -> assertThat(events).isEmpty());
    }

    private static SftpCopyPlan plan(String path) {
        var source = new SftpLocation(new SftpEndpoint.Local(), "/source");
        var destination = new SftpLocation(new SftpEndpoint.Local(), path);
        return new SftpCopyPlan(source, destination, List.of(), SftpCopyPlan.AccessPolicy.VOLUME, null, null);
    }

    static final class Transfers implements SftpTransferService {
        final List<SftpCopyPlan> started = new ArrayList<>();
        final AtomicBoolean cancelled = new AtomicBoolean();
        CompletableFuture<SftpCopyJob.Result> active;

        @Override public SftpCopyJob startCopy(SftpCopyPlan plan, Map<Integer, SftpCopyJob.Approval> approvals,
                                              BooleanSupplier current, Consumer<SftpCopyJob.Progress> progress) {
            started.add(plan);
            active = new CompletableFuture<>();
            return new SftpCopyJob(new SftpTransferHandle() {
                @Override public void cancel() { cancelled.set(true); }
                @Override public boolean cancelled() { return cancelled.get(); }
            }, active);
        }

        @Override public List<SftpFileEntry> list(SshConnectionParameters parameters, String dir) {
            throw new UnsupportedOperationException();
        }
        @Override public SftpTransferHandle download(SshConnectionParameters p, String remote, Path dir, String name,
                                                     boolean overwrite, SftpTransferListener listener) {
            throw new UnsupportedOperationException();
        }
        @Override public SftpTransferHandle upload(SshConnectionParameters p, Path local, String remote, boolean overwrite,
                                                   SftpTransferListener listener) {
            throw new UnsupportedOperationException();
        }
        @Override public boolean hasActiveOperations() { return false; }
        @Override public CompletableFuture<Void> closeAsync() { return CompletableFuture.completedFuture(null); }
    }
}
