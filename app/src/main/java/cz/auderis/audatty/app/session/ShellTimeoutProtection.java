package cz.auderis.audatty.app.session;

import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.ssh.SshTmuxTimeout;
import cz.auderis.audatty.terminal.core.ShellTimeoutSignal;
import lombok.extern.slf4j.Slf4j;

import javax.swing.Timer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Owns shell timeout state and companion cleanup for one connection attempt. */
@Slf4j
final class ShellTimeoutProtection {
    interface Desktop {
        ShellTimeoutSettings settings();
        boolean current(SessionConnectionAttempt attempt);
        boolean alternateScreen();
        long nanoTime();
        long clockOrigin();
        String sessionId();
        void inputBlocked(ShellTimeoutProtection owner, boolean blocked);
    }

    private static final byte[] HOLD_PROBE = "\u001b[983~".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] HOLD_DISPATCH = "\u001b[984~".getBytes(StandardCharsets.US_ASCII);
    private static final long HOLD_GUARD_NANOS = TimeUnit.SECONDS.toNanos(2);
    private record HoldRequest(ShellTimeoutSignal prompt, long startedAt, long duration, String action) {}

    private final SessionConnectionAttempt attempt;
    private final TmuxTimeoutControl tmuxTimeout;
    private final Desktop desktop;
    private final ShellTimeout shellTimeout = new ShellTimeout();
    private final Timer holdWatchdog = new Timer(2_000, event ->
            endHold("The shell did not confirm the hold. Check the Shell Timeout snippet and retry at an empty Bash prompt."));
    private volatile HoldRequest holdRequest;
    private boolean holdDispatched;
    private boolean tmuxControlUsed;
    private String tmuxGeneration = newTmuxGeneration();
    private boolean tmuxAcknowledgementPending;
    private long tmuxAcknowledgementAt;
    private List<Runnable> cancellationContinuations;
    private String diagnostic = "";
    private String reportedIssue = "";
    private long repeatedPrompts;
    private long lastReport;
    private boolean directFeedback;

    ShellTimeoutProtection(SessionConnectionAttempt attempt, TmuxTimeoutControl tmuxTimeout, Desktop desktop) {
        this.attempt = attempt;
        this.tmuxTimeout = tmuxTimeout;
        this.desktop = desktop;
        holdWatchdog.setRepeats(false);
    }

    void onSignal(ShellTimeoutSignal signal) {
        var policy = settings();
        boolean newPrompt = shellTimeout.receive(signal, now(), policy);
        if (newPrompt && signal.direct()) observeIssue(true);
        if (newPrompt && signal.direct() && directFeedback) {
            diagnostic = "";
            directFeedback = false;
        }
        if (newPrompt && signal.direct() && policy.hold() != ShellTimeoutSettings.Hold.OFF) {
            log.debug("Shell timeout prompt sessionId={} prompt={} reportedSeconds={} policySource={} holdMode={} holdMatchesSnippet={}",
                    desktop.sessionId(), signal.prompt(), signal.seconds(), policy.source(), policy.hold(),
                    ShellTimeout.matchesAction(signal, policy));
        }
        if (signal.direct()) observeHold(signal);
        else if (newPrompt) armTmuxPrompt(signal);
    }

    Optional<ShellTimeout.Warning> warning() {
        return Optional.ofNullable(shellTimeout.warning(now(), settings(), !desktop.alternateScreen()));
    }

    boolean held() { return shellTimeout.held(now()); }
    boolean holding() { return holdRequest != null; }
    long armedPanes() { return shellTimeout.armedPanes(now(), settings()); }
    String diagnostic() {
        if (desktop.alternateScreen()) return diagnostic;
        String issue = observeIssue(false);
        return diagnostic.isEmpty() ? issue : diagnostic;
    }

    // Count prompts, not repeated UI reads. Leaving a prompt is not evidence of recovery.
    private String observeIssue(boolean newPrompt) {
        var policy = settings();
        String mismatch = shellTimeout.directHoldMismatch(policy);
        String deadline = shellTimeout.deadlineDiagnostic(policy);
        String issue = (deadline + " " + mismatch).strip();
        if (issue.isEmpty() && !newPrompt) return issue;
        if (!issue.equals(reportedIssue)) {
            if (!reportedIssue.isEmpty()) summarize(issue.isEmpty() ? "RECOVERED" : "CHANGED");
            reportedIssue = issue;
            lastReport = now();
            if (!issue.isEmpty()) {
                log.warn("Shell timeout reason={} sessionId={}. {}",
                        mismatch.isEmpty() ? "NO_SHELL_DEADLINE" : "HOLD_SETTINGS_MISMATCH", desktop.sessionId(), issue);
            }
        } else if (newPrompt && !issue.isEmpty()) {
            repeatedPrompts++;
            if (now() - lastReport >= 300) summarize("PERSISTING");
        }
        return issue;
    }

    private void summarize(String state) {
        log.info("Shell timeout sessionId={} state={} repeatedPrompts={} previousIssue={}",
                desktop.sessionId(), state, repeatedPrompts, reportedIssue);
        lastReport = now();
        repeatedPrompts = 0;
    }

    private void finishReporting() {
        if (repeatedPrompts > 0) summarize("ENDED");
        reportedIssue = "";
    }
    boolean cancelling() { return cancellationContinuations != null; }

    void settingsChanged() {
        if (holding()) endHold("Shell timeout settings changed during the hold request.");
        if (tmuxControlUsed) cancel(() -> {});
    }

    void connectionClosed(boolean unexpected) {
        finishReporting();
        if (unexpected) reportMissedHold(true);
        shellTimeout.clear();
        tmuxAcknowledgementPending = false;
        if (holding()) endHold("The connection closed during the shell hold. Reconnect and check the shell state.");
    }

    void shutdown() {
        finishReporting();
        if (holding()) endHold("");
    }

    void forgetTmux() { tmuxControlUsed = false; }

    void alternateScreenEntered() {
        if (holding()) endHold("The terminal entered an alternate screen during the shell hold. Return to Bash and try again.");
    }

    void acknowledge() {
        if (!desktop.alternateScreen()) {
            if (shellTimeout.acknowledgeDirect(now(), settings())) {
                log.info("Shell timeout warning acknowledged sessionId={} source=terminal-keyboard", desktop.sessionId());
            }
        } else {
            shellTimeout.recordTmuxActivity();
            acknowledgeTmuxPane();
        }
    }

    void automaticHold(boolean displaySleep) {
        if (!desktop.alternateScreen()) requestHold(shellTimeout.candidate(now(), settings(), displaySleep), true);
        else if (!tmuxAcknowledgementPending) requestTmuxHold(shellTimeout.tmuxCandidate(now(), settings(), displaySleep, true), true);
    }

    void reportMissedHold(boolean closing) {
        if (desktop.alternateScreen() || !shellTimeout.takeMissedDirectHold(now(), settings(), closing)) return;
        directFeedback = true;
        diagnostic = closing
                ? "The session closed near the reported Bash timeout before an automatic hold was requested. Reconnect and check the shell timeout settings."
                : "The reported Bash timeout elapsed before an automatic hold was requested. Check the shell and reconnect if needed.";
        log.warn("Shell timeout reason=AUTOMATIC_HOLD_NOT_REQUESTED sessionId={}. {}", desktop.sessionId(), diagnostic);
    }

    boolean canHold() {
        return desktop.alternateScreen() ? shellTimeout.tmuxCandidate(now(), settings(), false, false) != null
                : shellTimeout.manualCandidate(now(), settings()) != null;
    }

    void hold() {
        if (desktop.alternateScreen()) requestTmuxHold(shellTimeout.tmuxCandidate(now(), settings(), false, false), false);
        else requestHold(shellTimeout.manualCandidate(now(), settings()), false);
    }

    private void requestHold(ShellTimeoutSignal candidate, boolean automatic) {
        if (candidate == null || attempt.handle == null || attempt.terminalSignalled()) return;
        shellTimeout.markAttempted(candidate, automatic);
        var request = beginHold(candidate);
        if (writeHoldKey(request, HOLD_PROBE)) {
            log.info("Shell timeout hold probe queued sessionId={} prompt={}", desktop.sessionId(), candidate.prompt());
        } else endHold("The session could not queue a hold. Try again at the next Bash prompt.");
    }

    private HoldRequest beginHold(ShellTimeoutSignal candidate) {
        diagnostic = "";
        var policy = settings();
        var request = new HoldRequest(candidate, desktop.nanoTime(), policy.holdSeconds(), policy.action());
        holdRequest = request;
        holdDispatched = false;
        desktop.inputBlocked(this, true);
        holdWatchdog.restart();
        return request;
    }

    private boolean writeHoldKey(HoldRequest request, byte[] key) {
        return attempt.handle != null && attempt.input.write(attempt.handle, key, () ->
                desktop.current(attempt) && holdRequest == request && !attempt.terminalSignalled()
                        && desktop.nanoTime() - request.startedAt() < HOLD_GUARD_NANOS);
    }

    private void observeHold(ShellTimeoutSignal signal) {
        var request = holdRequest;
        if (request == null || !request.prompt().direct()) return;
        if (!ShellTimeout.matches(request.prompt(), signal)) {
            if (signal.kind() == ShellTimeoutSignal.Kind.PROMPT) endHold("The Bash prompt changed before the hold. Try again at the new prompt.");
            return;
        }
        switch (signal.kind()) {
            case READY -> {
                if (!holdDispatched) {
                    holdDispatched = true;
                    if (!writeHoldKey(request, dispatchKeys(request))) endHold("The session could not dispatch the hold. Try again at the next Bash prompt.");
                }
            }
            case REJECTED -> endHold(request.prompt().acceptsHoldParameters()
                    ? "Bash declined the hold. Check that the configured hold function is available and clear the draft if needed."
                    : "Bash declined the hold. Finish or clear the draft before trying again.");
            case STARTED -> {
                if (holdDispatched && (!request.prompt().acceptsHoldParameters() || signal.holdSeconds() == request.duration())) {
                    shellTimeout.markHeld(signal, now(), request.duration());
                    endHold("");
                    log.info("Shell timeout hold started sessionId={}", desktop.sessionId());
                }
            }
            case LEAVE -> { if (!holdDispatched) endHold("Bash left the prompt before the hold. Try again at the next prompt."); }
            case PROMPT -> { }
        }
    }

    private static byte[] dispatchKeys(HoldRequest request) {
        if (!request.prompt().acceptsHoldParameters()) return HOLD_DISPATCH;
        // Every nibble uses a private Readline binding. No command text or Enter is sent.
        var dispatch = new StringBuilder();
        byte[] arguments = (request.duration() + ":" + request.action()).getBytes(StandardCharsets.US_ASCII);
        for (byte value : arguments) {
            dispatch.append("\u001b[").append(9900 + (value >>> 4)).append('~');
            dispatch.append("\u001b[").append(9900 + (value & 15)).append('~');
        }
        return dispatch.append("\u001b[984~").toString().getBytes(StandardCharsets.US_ASCII);
    }

    private void endHold(String message) {
        directFeedback = holdRequest != null && holdRequest.prompt().direct();
        holdRequest = null;
        holdWatchdog.stop();
        desktop.inputBlocked(this, false);
        diagnostic = message;
        if (!message.isEmpty()) log.info("Shell timeout hold sessionId={}: {}", desktop.sessionId(), message);
    }

    private void armTmuxPrompt(ShellTimeoutSignal signal) {
        if (attempt.input.operatorOnly()) return;
        var policy = settings();
        if (!policy.protectDetachedTmux() || !ShellTimeout.matchesAction(signal, policy) || !shellTimeout.mayArm(signal)
                || !signal.tmuxServer().matches("tmux-[0-9]{1,10}") || attempt.handle == null || attempt.verifiedBinding.isEmpty()) return;
        int fixed = fixedTimeoutSeconds();
        if (fixed == 0 && signal.seconds() <= 0) return;
        var request = SshTmuxTimeout.arm(tmuxGeneration, tmuxPrompt(signal), fixed, policy.holdSeconds(), policy.action());
        tmuxControlUsed = true;
        if (!tmuxTimeout.submit(attempt.handle, request, () -> desktop.current(attempt) && !attempt.input.operatorOnly(), reply -> {
            if (!policy.equals(settings())) return;
            if (reply.status() == SshTmuxTimeout.Status.ARMED) {
                shellTimeout.markArmed(signal);
                setTmuxDiagnostic("");
            } else if (reply.status() == SshTmuxTimeout.Status.UNAVAILABLE) {
                setTmuxDiagnostic("Detached tmux protection is unavailable. Install the companion and attach with audatty_tmux.");
            }
        })) setTmuxDiagnostic("The tmux companion is busy. Check the session and try again at a new prompt.");
    }

    private void acknowledgeTmuxPane() {
        if (attempt.input.operatorOnly()) return;
        long time = desktop.nanoTime();
        if (!settings().protectDetachedTmux() || attempt.handle == null || attempt.verifiedBinding.isEmpty()
                || warning().isEmpty() || holding() || tmuxAcknowledgementPending
                || time - tmuxAcknowledgementAt < TimeUnit.MILLISECONDS.toNanos(750)) return;
        tmuxAcknowledgementAt = time;
        tmuxAcknowledgementPending = tmuxTimeout.submit(attempt.handle,
                SshTmuxTimeout.acknowledge(settings().warningSeconds(), fixedTimeoutSeconds()),
                () -> desktop.current(attempt), reply -> {
                    tmuxAcknowledgementPending = false;
                    if (reply.status() == SshTmuxTimeout.Status.ACKNOWLEDGED) {
                        shellTimeout.markAcknowledged(reply.prompt());
                        log.info("Tmux timeout warning acknowledged sessionId={} source=terminal-keyboard", desktop.sessionId());
                    }
                });
    }

    private void requestTmuxHold(ShellTimeoutSignal signal, boolean automatic) {
        if (signal == null || attempt.handle == null || attempt.verifiedBinding.isEmpty()
                || !signal.tmuxServer().matches("tmux-[0-9]{1,10}")) return;
        if (automatic) shellTimeout.markAttempted(signal, true);
        var hold = beginHold(signal);
        tmuxControlUsed = true;
        var command = automatic ? SshTmuxTimeout.hold(tmuxPrompt(signal), hold.duration(), hold.action())
                : SshTmuxTimeout.holdActive(hold.duration(), hold.action());
        BooleanSupplier current = () -> desktop.current(attempt) && !attempt.terminalSignalled() && holdRequest == hold
                && desktop.nanoTime() - hold.startedAt() < HOLD_GUARD_NANOS;
        BooleanSupplier promptStillReady = () -> current.getAsBoolean()
                && desktop.nanoTime() - hold.startedAt() < TimeUnit.SECONDS.toNanos(1);
        if (!tmuxTimeout.submit(attempt.handle, command, current, reply -> {
            if (reply.status() != SshTmuxTimeout.Status.READY) finishTmuxHold(reply, hold, automatic);
            else if (!promptStillReady.getAsBoolean() || !tmuxTimeout.submit(attempt.handle,
                    SshTmuxTimeout.commitHold(reply.nonce()), current, result -> finishTmuxHold(result, hold, automatic))) {
                endHold("The tmux prompt permit expired. Try again at an empty Bash prompt.");
            }
        })) endHold("The tmux companion is busy. Try again at an empty Bash prompt.");
    }

    private void finishTmuxHold(SshTmuxTimeout.Response reply, HoldRequest hold, boolean automatic) {
        switch (reply.status()) {
            case STARTED -> {
                if (automatic) shellTimeout.markHeld(hold.prompt(), now(), hold.duration());
                else shellTimeout.markUnidentifiedTmuxHold(TimeUnit.NANOSECONDS.toSeconds(hold.startedAt() - desktop.clockOrigin()),
                        hold.duration(), now());
                endHold("");
                log.info("Tmux shell timeout hold started sessionId={}", desktop.sessionId());
            }
            case REJECTED -> endHold("Bash declined the tmux hold. Finish or clear the draft before trying again.");
            case CLIENT_PRESENT -> endHold("Another tmux client can access the pane. Close the other client before requesting a hold.");
            case PROMPT_CHANGED, EXPIRED -> endHold("The tmux pane or prompt permit changed. Try again at an empty Bash prompt.");
            default -> endHold("The tmux companion did not confirm a hold. Check the companion and try again.");
        }
    }

    void cancel(Runnable continuation) {
        tmuxAcknowledgementPending = false;
        if (cancellationContinuations != null) {
            cancellationContinuations.add(() -> cancel(continuation));
            return;
        }
        if (!tmuxControlUsed || attempt.handle == null) {
            continuation.run();
            return;
        }
        tmuxControlUsed = false;
        var generation = tmuxGeneration;
        tmuxGeneration = newTmuxGeneration();
        var continuations = new ArrayList<Runnable>();
        continuations.add(continuation);
        cancellationContinuations = continuations;
        tmuxTimeout.cancel(attempt.handle, generation, reply -> {
            cancellationContinuations = null;
            shellTimeout.clearArmedPanes();
            if (reply.status() != SshTmuxTimeout.Status.CANCELLED) {
                setTmuxDiagnostic("Cancellation of detached tmux protection was unconfirmed. Check the pane before its deadline.");
            }
            continuations.forEach(Runnable::run);
        });
    }

    void suspendForInstallation(java.util.function.Consumer<Boolean> ready) {
        if (cancellationContinuations != null) {
            cancellationContinuations.add(() -> suspendForInstallation(ready));
        } else if (!tmuxControlUsed) {
            ready.accept(true);
        } else {
            var generation = tmuxGeneration;
            tmuxTimeout.cancel(attempt.handle, generation, reply -> {
                boolean confirmed = reply.status() == SshTmuxTimeout.Status.CANCELLED;
                if (confirmed && generation.equals(tmuxGeneration)) {
                    tmuxGeneration = newTmuxGeneration();
                    tmuxControlUsed = false;
                    tmuxAcknowledgementPending = false;
                    shellTimeout.clearArmedPanes();
                }
                ready.accept(confirmed);
            });
        }
    }

    private int fixedTimeoutSeconds() {
        return settings().source() == ShellTimeoutSettings.Source.FIXED ? settings().fixedSeconds() : 0;
    }
    private static String newTmuxGeneration() { return java.util.UUID.randomUUID().toString().replace("-", ""); }
    private void setTmuxDiagnostic(String message) {
        directFeedback = false;
        if (!diagnostic.equals(message)) {
            diagnostic = message;
            if (!message.isEmpty()) log.info("Shell timeout companion: {}", message);
        }
    }
    private static SshTmuxTimeout.Prompt tmuxPrompt(ShellTimeoutSignal signal) {
        return new SshTmuxTimeout.Prompt(signal.tmuxServer(), signal.pane(), signal.shell(), signal.prompt());
    }
    private ShellTimeoutSettings settings() { return desktop.settings(); }
    private long now() { return TimeUnit.NANOSECONDS.toSeconds(desktop.nanoTime() - desktop.clockOrigin()); }
}
