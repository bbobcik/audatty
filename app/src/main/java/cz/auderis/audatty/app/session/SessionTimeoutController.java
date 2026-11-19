package cz.auderis.audatty.app.session;

import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Owns session timeout policy and the input block across attempt retirement. */
final class SessionTimeoutController {
    private final TerminalPanel terminalPanel;
    private final SessionClipboardRequests clipboardRequests;
    private final SessionCommandTracking commands;
    private final Supplier<SessionConnectionAttempt> currentAttempt;
    private final BooleanSupplier connected;
    private final BooleanSupplier closed;
    private ShellTimeoutProtection inputBlockOwner;
    private String retiredTimeoutDiagnostic = "";
    private ShellTimeoutSettings timeoutSettings = ShellTimeoutSettings.defaults();

    SessionTimeoutController(TerminalPanel terminalPanel, SessionClipboardRequests clipboardRequests,
                             SessionCommandTracking commands, Supplier<SessionConnectionAttempt> currentAttempt,
                             BooleanSupplier connected, BooleanSupplier closed) {
        this.terminalPanel = terminalPanel;
        this.clipboardRequests = clipboardRequests;
        this.commands = commands;
        this.currentAttempt = currentAttempt;
        this.connected = connected;
        this.closed = closed;
    }

    void clearRetiredDiagnostic() { retiredTimeoutDiagnostic = ""; }
    void rememberRetiredDiagnostic(SessionConnectionAttempt attempt) {
        retiredTimeoutDiagnostic = attempt.timeoutProtection.diagnostic();
    }

    void setShellTimeoutSettings(ShellTimeoutSettings policy) {
        var protection = currentProtection();
        if (!timeoutSettings.equals(policy) && protection != null) protection.settingsChanged();
        timeoutSettings = policy;
    }

    ShellTimeoutSettings shellTimeoutSettings() { return timeoutSettings; }

    ShellTimeout.Warning shellTimeoutWarning() {
        var protection = currentProtection();
        return connected.getAsBoolean() && protection != null
                ? protection.warning().orElse(null) : null;
    }

    boolean shellHeld() {
        var protection = currentProtection();
        return connected.getAsBoolean() && protection != null && protection.held();
    }

    void acknowledgeShellTimeout() {
        var protection = currentProtection();
        if (protection != null) protection.acknowledge();
    }

    void runAutomaticShellHold(boolean displaySleep) {
        var protection = currentProtection();
        if (protection != null) protection.reportMissedHold(false);
        if (canRequestShellHold()) protection.automaticHold(displaySleep);
    }

    boolean canHoldShell() {
        return canRequestShellHold() && currentProtection().canHold();
    }

    void holdShell() {
        if (canRequestShellHold()) currentProtection().hold();
    }

    String shellTimeoutDiagnostic() {
        var protection = currentProtection();
        return protection == null ? retiredTimeoutDiagnostic : protection.diagnostic();
    }

    private boolean canRequestShellHold() {
        var protection = currentProtection();
        return !closed.getAsBoolean() && connected.getAsBoolean() && protection != null
                && !currentAttempt.get().input.operatorOnly() && !protection.holding()
                && !clipboardRequests.approvalPending() && !commands.hasUnsettledCommand();
    }

    long armedTmuxPanes() {
        var protection = currentProtection();
        return protection == null ? 0 : protection.armedPanes();
    }

    void cancelTmuxProtection(SessionConnectionAttempt attempt, Runnable continuation) {
        if (attempt == null) continuation.run();
        else attempt.timeoutProtection.cancel(continuation);
    }

    ShellTimeoutProtection currentProtection() {
        var attempt = currentAttempt.get();
        return attempt == null ? null : attempt.timeoutProtection;
    }

    boolean holdActive() {
        var protection = currentProtection();
        return protection != null && protection.holding();
    }

    void setTimeoutInputBlocked(ShellTimeoutProtection owner, boolean blocked) {
        if (blocked) {
            inputBlockOwner = owner;
            terminalPanel.setLocalInputBlocked(true);
        } else if (inputBlockOwner == owner) {
            inputBlockOwner = null;
            terminalPanel.setLocalInputBlocked(false);
        }
    }

    void retireTimeoutProtection(SessionConnectionAttempt attempt, boolean unexpected) {
        attempt.timeoutProtection.connectionClosed(unexpected);
        retiredTimeoutDiagnostic = attempt.timeoutProtection.diagnostic();
    }

}
