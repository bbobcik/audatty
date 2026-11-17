package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;

import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.CompletionStage;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** EDT state machine for exit confirmation and observation of one cleanup operation. */
@Slf4j
final class ApplicationShutdown {

    private final BooleanSupplier needsConfirmation;
    private final BooleanSupplier confirm;
    private final Supplier<CompletionStage<Void>> beginCleanup;
    private final Consumer<Runnable> postToEdt;
    private final Function<Runnable, Runnable> startTimer;
    private final Runnable finish;
    private final Runnable showProgress;
    private final Consumer<String> showIssue;
    private final Consumer<String> showFailure;
    private boolean confirming;
    private volatile boolean started;
    private boolean complete;
    private boolean waiting;
    private int watch;
    private boolean failed;
    private Runnable stopTimer = () -> {};

    ApplicationShutdown(BooleanSupplier needsConfirmation, BooleanSupplier confirm,
                        Supplier<CompletionStage<Void>> beginCleanup, Consumer<Runnable> postToEdt,
                        Function<Runnable, Runnable> startTimer, Runnable finish,
                        Runnable showProgress, Consumer<String> showIssue, Consumer<String> showFailure) {
        this.needsConfirmation = needsConfirmation;
        this.confirm = confirm;
        this.beginCleanup = beginCleanup;
        this.postToEdt = postToEdt;
        this.startTimer = startTimer;
        this.finish = finish;
        this.showProgress = showProgress;
        this.showIssue = showIssue;
        this.showFailure = showFailure;
    }

    boolean acceptsSessions() {
        return !started;
    }

    void request() {
        if (complete || confirming || waiting || failed) {
            return;
        }
        if (!started) {
            confirming = true;
            try {
                if (needsConfirmation.getAsBoolean() && !confirm.getAsBoolean()) {
                    return;
                }
            } finally {
                confirming = false;
            }
            started = true;
            try {
                beginWatch();
                beginCleanup.get().whenComplete((_, error) -> postToEdt.accept(() -> cleaned(error)));
            } catch (RuntimeException error) {
                cleaned(error);
            }
        } else {
            beginWatch();
        }
    }

    private void beginWatch() {
        waiting = true;
        showProgress.run();
        int currentWatch = ++watch;
        stopTimer = startTimer.apply(() -> {
            if (!complete && waiting && watch == currentWatch) {
                waiting = false;
                showIssue.accept(OperationDiagnostics.report(log, "Close Audatty", "CLEANUP_PENDING",
                        "Audatty is still closing connections. If an SSH prompt is open, dismiss it, then choose Retry to keep waiting."));
            }
        });
    }

    private void cleaned(Throwable error) {
        stopTimer.run();
        waiting = false;
        if (error != null) {
            failed = true;
            showFailure.accept(OperationDiagnostics.report(log, "Close Audatty", error.getClass().getSimpleName(),
                    "Audatty could not finish closing its connections. Check active sessions and transfers before starting another instance."));
            return;
        }
        complete = true;
        finish.run();
    }
}
