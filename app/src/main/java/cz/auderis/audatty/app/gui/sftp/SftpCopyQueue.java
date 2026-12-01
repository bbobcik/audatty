package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.ssh.SftpCopyJob;
import cz.auderis.audatty.ssh.SftpCopyPlan;
import cz.auderis.audatty.ssh.SftpTransferService;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static cz.auderis.audatty.ssh.SftpCopyJob.Status;
import static cz.auderis.audatty.ssh.SftpCopyPlan.Reason;

/** Dialog-owned FIFO. Queue state changes on the EDT, with a volatile latest progress sample. */
final class SftpCopyQueue {
    private final SftpTransferService service;
    private final Executor worker;
    private final Runnable changed;
    private final SftpCompletionNotice notices;
    private final Map<Long, Entry> history = new LinkedHashMap<>();
    private final ArrayDeque<Entry> pending = new ArrayDeque<>();
    private final CompletableFuture<Void> closed = new CompletableFuture<>();
    private Entry active;
    private long nextId;
    private boolean closing;

    SftpCopyQueue(SftpTransferService service, Executor worker, Runnable changed) {
        this(service, worker, changed, new SftpCompletionNotice(System::nanoTime, ignored -> {}));
    }

    SftpCopyQueue(SftpTransferService service, Executor worker, Runnable changed, SftpCompletionNotice notices) {
        this.service = service;
        this.worker = worker;
        this.changed = changed;
        this.notices = notices;
    }

    void enqueue(SftpCopyPlan plan, Map<Integer, SftpCopyJob.Approval> approvals, BooleanSupplier current) {
        enqueue(plan, approvals, new Target(plan.sourceDirectory().path(), plan.destinationDirectory().path(),
                current, ignored -> {}, ignored -> {}));
    }

    long enqueue(SftpCopyPlan plan, Map<Integer, SftpCopyJob.Approval> approvals, Target target) {
        if (closing) throw new IllegalStateException("SFTP queue is closing");
        var entry = new Entry(++nextId, plan, Map.copyOf(approvals), target);
        history.put(entry.id, entry);
        pending.add(entry);
        changed.run();
        startNext();
        return entry.id;
    }

    List<Entry> entries() { return List.copyOf(history.values()); }

    boolean hasPendingWork() { return active != null || !pending.isEmpty(); }

    void cancel(long jobId) {
        var entry = history.get(jobId);
        if (entry == null || entry.result != null) return;
        if (entry == active) {
            entry.operatorCancelled = true;
            entry.job.handle().cancel();
        } else if (pending.remove(entry)) {
            finish(entry, cancelled(entry.plan, Reason.CANCELLED));
        }
    }

    void cancelUnavailable() {
        for (var entry : List.copyOf(pending)) {
            if (!entry.target.current().getAsBoolean() && pending.remove(entry)) {
                finish(entry, cancelled(entry.plan, Reason.UNAVAILABLE));
            }
        }
        if (active != null && !active.target.current().getAsBoolean()) active.job.handle().cancel();
    }

    CompletionStage<SftpCopyPlan> prepareRetry(long jobId) {
        var entry = history.get(jobId);
        if (closing || entry == null || entry.incomplete().isEmpty() || !entry.target.current().getAsBoolean()) {
            return CompletableFuture.failedFuture(new IOException("This copy cannot be retried"));
        }
        Set<Integer> incomplete = entry.incomplete();
        return CompletableFuture.supplyAsync(() -> {
            try {
                return service.prepareRetry(entry.plan, incomplete);
            } catch (IOException failure) {
                throw new CompletionException(failure);
            }
        }, worker);
    }

    CompletionStage<Void> closeAsync() {
        if (closing) return closed;
        closing = true;
        while (!pending.isEmpty()) {
            var entry = pending.removeFirst();
            finish(entry, cancelled(entry.plan, Reason.CANCELLED));
        }
        if (active == null) closed.complete(null);
        else {
            active.operatorCancelled = true;
            active.job.handle().cancel();
        }
        return closed;
    }

    private void startNext() {
        while (!closing && active == null && !pending.isEmpty()) {
            var entry = pending.removeFirst();
            if (!entry.target.current().getAsBoolean()) {
                finish(entry, cancelled(entry.plan, Reason.UNAVAILABLE));
                continue;
            }
            var ticket = notices.started(SftpCompletionNotice.Operation.COPY);
            try {
                entry.job = service.startCopy(entry.plan, entry.approvals, entry.target.current(),
                        progress -> entry.progress = progress);
            } catch (RuntimeException rejected) {
                finish(entry, cancelled(entry.plan, Reason.UNAVAILABLE));
                continue;
            }
            active = entry;
            entry.job.result().whenComplete((result, failure) -> {
                long finishedAt = notices.time();
                boolean operatorCancelled = entry.operatorCancelled;
                var finished = failure == null ? result : cancelled(entry.plan, Reason.COPY_FAILED);
                SwingUtilities.invokeLater(() -> {
                    active = null;
                    finish(entry, finished);
                    if (closing) closed.complete(null);
                    else startNext();
                });
                int complete = (int) finished.items().stream().filter(item -> item.status() == Status.COPIED).count();
                int remaining = (int) finished.items().stream()
                        .filter(item -> item.status() == Status.FAILED || item.status() == Status.CANCELLED
                                || item.status() == Status.REVIEW_REQUIRED).count();
                var outcome = SftpCompletionNotice.outcome(complete, remaining, operatorCancelled);
                if (outcome == SftpCompletionNotice.Outcome.SUCCEEDED && complete == 0 && finished.warning() != null) {
                    outcome = SftpCompletionNotice.Outcome.FAILED;
                }
                ticket.finishAt(finishedAt, outcome, complete, remaining);
            });
            entry.target.started().accept(entry);
            changed.run();
        }
    }

    private void finish(Entry entry, SftpCopyJob.Result result) {
        entry.result = result;
        entry.target.finished().accept(entry);
        changed.run();
    }

    private static SftpCopyJob.Result cancelled(SftpCopyPlan plan, Reason reason) {
        return new SftpCopyJob.Result(plan.items().stream()
                .map(item -> new SftpCopyJob.ItemResult(item.id(), Status.CANCELLED, reason)).toList(), reason);
    }

    record Target(String source, String destination, BooleanSupplier current,
                  Consumer<Entry> started, Consumer<Entry> finished) {}

    static final class Entry {
        final long id;
        final SftpCopyPlan plan;
        final Target target;
        private final Map<Integer, SftpCopyJob.Approval> approvals;
        SftpCopyJob job;
        volatile SftpCopyJob.Progress progress;
        volatile boolean operatorCancelled;
        SftpCopyJob.Result result;

        Entry(long id, SftpCopyPlan plan, Map<Integer, SftpCopyJob.Approval> approvals, Target target) {
            this.id = id;
            this.plan = plan;
            this.approvals = approvals;
            this.target = target;
        }

        boolean replacing() {
            return approvals.values().stream().anyMatch(choice -> choice.decision() == SftpCopyJob.Decision.REPLACE);
        }

        Set<Integer> incomplete() {
            if (result == null) return Set.of();
            return result.items().stream()
                    .filter(item -> item.status() == Status.FAILED || item.status() == Status.CANCELLED
                            || item.status() == Status.REVIEW_REQUIRED)
                    .map(SftpCopyJob.ItemResult::itemId).collect(Collectors.toUnmodifiableSet());
        }
    }
}
