package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.app.sftp.SftpTransferActivity;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import cz.auderis.audatty.ssh.*;
import lombok.extern.slf4j.Slf4j;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.*;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.*;

/** Prepares and admits a copy to a dialog-owned queue. */
@Slf4j
final class SftpCopyWorkflow {
    interface Review {
        Optional<Map<Integer, SftpCopyJob.Approval>> show(SftpCopyPlan plan, String source, String destination);
    }

    record Request(SftpLocation source, SftpLocation destination, List<SftpFileEntry> items,
                   String sourceName, String destinationName, BooleanSupplier listingCurrent,
                   BooleanSupplier endpointsCurrent, BooleanSupplier sourceAvailable, BooleanSupplier destinationAvailable,
                   Consumer<SftpTransferActivity> sourceActivity, Consumer<SftpTransferActivity> destinationActivity,
                   Supplier<Consumer<SftpTransferActivity>> sourceJournal,
                   Supplier<Consumer<SftpTransferActivity>> destinationJournal, Consumer<SftpLocation> refreshDestination) {
        Request { items = List.copyOf(items); }
    }

    private final SftpTransferService service;
    private final SftpCopyQueue queue;
    private final Executor worker;
    private final Executor display;
    private final Review review;
    private final Consumer<String> status;
    private final BooleanSupplier open;

    SftpCopyWorkflow(SftpTransferService service, SftpCopyQueue queue, Executor worker, Executor display,
                     Review review, Consumer<String> status, BooleanSupplier open) {
        this.service = service;
        this.queue = queue;
        this.worker = worker;
        this.display = display;
        this.review = review;
        this.status = status;
        this.open = open;
    }

    void prepare(Request request) {
        status.accept("Preparing copy…");
        worker.execute(() -> {
            try {
                var plan = service.prepareCopy(request.source(), request.items(), request.destination());
                display.execute(() -> {
                    if (!open.getAsBoolean()) return;
                    if (!admissible(request)) { changed(); return; }
                    status.accept(" ");
                    review.show(plan, request.sourceName(), request.destinationName()).ifPresent(approval -> {
                        if (!open.getAsBoolean()) return;
                        if (!admissible(request)) { changed(); return; }
                        queue.enqueue(plan, approval, target(request));
                    });
                });
            } catch (IOException | RuntimeException failure) {
                display.execute(() -> {
                    if (open.getAsBoolean()) status.accept(OperationDiagnostics.forFailure(log, "Prepare SFTP copy", failure,
                            "The copy could not be prepared. Check both directories, connections, and permissions."));
                });
            }
        });
    }

    private boolean admissible(Request request) {
        return request.listingCurrent().getAsBoolean() && request.endpointsCurrent().getAsBoolean();
    }

    private void changed() {
        status.accept(OperationDiagnostics.report(log, "Review SFTP copy", "SFTP_SELECTION_CHANGED",
                "The source or destination selection changed. Select the files and review the copy again."));
    }

    private SftpCopyQueue.Target target(Request request) {
        BooleanSupplier current = () -> onEdt(() -> open.getAsBoolean() && request.endpointsCurrent().getAsBoolean());
        var sourceJournal = request.sourceJournal().get();
        var destinationJournal = request.destinationJournal().get();
        return new SftpCopyQueue.Target(request.sourceName(), request.destinationName(), current,
                entry -> recordActivity(entry, request, "STARTED", sourceJournal, destinationJournal),
                entry -> {
                    var result = entry.result;
                    var reasons = EnumSet.noneOf(SftpCopyPlan.Reason.class);
                    if (result.warning() != null) reasons.add(result.warning());
                    result.items().forEach(item -> {
                        if (item.reason() != null && item.reason() != SftpCopyPlan.Reason.USER_SKIP) reasons.add(item.reason());
                    });
                    reasons.forEach(reason -> OperationDiagnostics.report(log, "SFTP copy", reason.name(), SftpCopyMessages.advice(reason)));
                    if (entry.job != null) {
                        String phase = result.items().stream().anyMatch(item -> item.status() == SftpCopyJob.Status.FAILED
                                || item.status() == SftpCopyJob.Status.REVIEW_REQUIRED) ? "FAILED"
                                : result.items().stream().anyMatch(item -> item.status() == SftpCopyJob.Status.CANCELLED)
                                        ? "CANCELLED" : "COMPLETED";
                        recordActivity(entry, request, phase, sourceJournal, destinationJournal);
                    }
                    if (open.getAsBoolean() && result.items().stream().anyMatch(item -> item.status() == SftpCopyJob.Status.COPIED))
                        request.refreshDestination().accept(entry.plan.destinationDirectory());
                });
    }

    private static void recordActivity(SftpCopyQueue.Entry entry, Request request, String phase,
                                       Consumer<SftpTransferActivity> sourceJournal, Consumer<SftpTransferActivity> destinationJournal) {
        var progress = entry.progress;
        long bytes = progress == null ? 0L : progress.transferredBytes();
        long total = progress == null ? -1L : progress.totalBytes();
        var source = new SftpTransferActivity("DOWNLOAD", phase, entry.replacing(), bytes, total);
        var destination = new SftpTransferActivity("UPLOAD", phase, entry.replacing(), bytes, total);
        request.sourceActivity().accept(source);
        request.destinationActivity().accept(destination);
        if (request.sourceAvailable().getAsBoolean()) sourceJournal.accept(source);
        if (request.destinationAvailable().getAsBoolean()) destinationJournal.accept(destination);
    }

    private static boolean onEdt(BooleanSupplier condition) {
        if (SwingUtilities.isEventDispatchThread()) return condition.getAsBoolean();
        var allowed = new AtomicBoolean();
        try { SwingUtilities.invokeAndWait(() -> allowed.set(condition.getAsBoolean())); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return false; }
        catch (InvocationTargetException failure) { return false; }
        return allowed.get();
    }
}
