package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.ssh.*;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.slf4j.LoggerFactory;
import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.*;
import static org.assertj.core.api.Assertions.assertThat;

class SftpCopyWorkflowTest {
    enum Scenario { ENDPOINT_LOSS_DURING_REVIEW, NAVIGATION_AFTER_ENQUEUE }

    @ParameterizedTest
    @EnumSource(Scenario.class)
    void endpointLossDuringReviewRejectsTheJobAndLaterNavigationDoesNotCancelAnAcceptedJob(Scenario scenario) throws Exception {
        var service = new Transfers();
        var listing = new AtomicBoolean(true);
        var endpoints = new AtomicBoolean(true);
        var status = new ArrayList<String>();
        var source = new SftpLocation(new SftpEndpoint.Local(), "/source");
        var destination = new SftpLocation(new SftpEndpoint.Local(), "/destination");
        var logger = (Logger) LoggerFactory.getLogger(SftpCopyWorkflow.class);
        var logs = new ListAppender<ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        var background = new ArrayDeque<Runnable>();
        var display = new ArrayDeque<Runnable>();
        var queue = new SftpCopyQueue(service, Runnable::run, () -> {});
        var workflow = new SftpCopyWorkflow(service, queue, background::add, display::add,
                (plan, from, to) -> {
                    if (scenario == Scenario.ENDPOINT_LOSS_DURING_REVIEW) endpoints.set(false);
                    return Optional.of(Map.of());
                }, status::add, () -> true);
        var request = new SftpCopyWorkflow.Request(source, destination, List.of(), "source label", "destination label",
                listing::get, endpoints::get, endpoints::get, endpoints::get, ignored -> {}, ignored -> {},
                () -> ignored -> {}, () -> ignored -> {}, ignored -> {});
        try {
            SwingUtilities.invokeAndWait(() -> workflow.prepare(request));
            background.removeFirst().run();
            SwingUtilities.invokeAndWait(() -> {
                display.removeFirst().run();
                var enqueuedJobs = queue.entries();
                if (scenario == Scenario.ENDPOINT_LOSS_DURING_REVIEW) {
                    assertThat(enqueuedJobs).isEmpty();
                    assertThat(service.started).isEmpty();
                    assertThat(status).contains("The source or destination selection changed. Select the files and review the copy again.");
                    assertThat(logs.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
                            .contains("SFTP_SELECTION_CHANGED", status.getLast()));
                } else {
                    listing.set(false);
                    assertThat(enqueuedJobs).hasSize(1);
                    assertThat(enqueuedJobs.getFirst().target.current().getAsBoolean()).isTrue();
                    assertThat(service.current.getAsBoolean()).isTrue();
                    assertThat(enqueuedJobs.getFirst().plan.sourceDirectory()).isEqualTo(source);
                    assertThat(enqueuedJobs.getFirst().plan.destinationDirectory()).isEqualTo(destination);
                    assertThat(enqueuedJobs.getFirst().target.source()).isEqualTo("source label");
                    assertThat(enqueuedJobs.getFirst().target.destination()).isEqualTo("destination label");
                }
                });
        } finally {
            logger.detachAppender(logs);
            logs.stop();
        }
    }

    private static final class Transfers implements SftpTransferService {
        final List<SftpCopyPlan> started = new ArrayList<>();
        BooleanSupplier current;
        @Override public SftpCopyPlan prepareCopy(SftpLocation source, List<SftpFileEntry> items, SftpLocation destination) {
            return new SftpCopyPlan(source, destination, List.of(), SftpCopyPlan.AccessPolicy.VOLUME, null, null);
        }
        @Override public SftpCopyJob startCopy(SftpCopyPlan plan, Map<Integer, SftpCopyJob.Approval> approvals,
                                                BooleanSupplier current, Consumer<SftpCopyJob.Progress> progress) {
            this.current = current;
            started.add(plan);
            return new SftpCopyJob(new SftpTransferHandle() {
                @Override public void cancel() {}
                @Override public boolean cancelled() { return false; }
            }, new CompletableFuture<>());
        }
        @Override public List<SftpFileEntry> list(SshConnectionParameters p, String dir) { throw new UnsupportedOperationException(); }
        @Override public SftpTransferHandle download(SshConnectionParameters p, String remote, Path dir, String name, boolean overwrite, SftpTransferListener listener) { throw new UnsupportedOperationException(); }
        @Override public SftpTransferHandle upload(SshConnectionParameters p, Path local, String remote, boolean overwrite, SftpTransferListener listener) { throw new UnsupportedOperationException(); }
        @Override public boolean hasActiveOperations() { return false; }
        @Override public CompletableFuture<Void> closeAsync() { return CompletableFuture.completedFuture(null); }
    }
}
