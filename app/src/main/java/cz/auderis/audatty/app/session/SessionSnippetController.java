package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.semantic.SessionShellState;
import cz.auderis.audatty.app.snippets.SnippetInstallPlan;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.function.*;

/** Owns one wizard's capability; commands still use shared paste inspection. */
final class SessionSnippetController implements SnippetInstallSession {
    private final SessionConnectionAttempt attempt;
    private final SessionInputWriter.SnippetLease lease;
    private final TerminalPanel panel;
    private final BooleanSupplier current, alternate;
    private final Supplier<SessionShellState> shell;
    private final LongSupplier promptRevision;
    private final Runnable released, changed;
    private Runnable removeListener = () -> {};
    private volatile boolean closed, ready;

    SessionSnippetController(SessionConnectionAttempt attempt, SessionInputWriter.SnippetLease lease, TerminalPanel panel,
                             BooleanSupplier current, BooleanSupplier alternate, Supplier<SessionShellState> shell,
                             LongSupplier promptRevision, Runnable released, Runnable changed) {
        this.attempt = attempt; this.lease = lease; this.panel = panel; this.current = current; this.alternate = alternate;
        this.shell = shell; this.promptRevision = promptRevision; this.released = released; this.changed = changed;
    }
    void listener(Runnable remove) { removeListener = remove; }
    void ready(boolean accepted) { if (!isCurrent()) return; if (!accepted) close(); else { ready = true; changed.run(); } }
    @Override public boolean isCurrent() { return !closed && current.getAsBoolean() && !attempt.terminalSignalled(); }
    @Override public boolean readyToSubmit() { return isCurrent() && ready; }
    @Override public PromptReadiness promptReadiness() {
        if (alternate.getAsBoolean()) return PromptReadiness.BUSY;
        return switch (shell.get()) {
            case PROMPT_IDLE -> PromptReadiness.READY;
            case UNKNOWN, COMMAND_FINISHED -> PromptReadiness.UNKNOWN;
            default -> PromptReadiness.BUSY;
        };
    }
    @Override public CompletionStage<CommandReceipt.WriteDisposition> submit(SnippetInstallPlan.Key key, SnippetInstallPlan.Phase phase,
                                                                          String command, boolean acknowledged) {
        var result = new CompletableFuture<CommandReceipt.WriteDisposition>();
        if (!readyToSubmit() || promptReadiness() == PromptReadiness.BUSY
                || promptReadiness() == PromptReadiness.UNKNOWN && !acknowledged
                || command.getBytes(StandardCharsets.UTF_8).length + 16 > SessionInputWriter.MAX_PENDING_BYTES) {
            result.complete(CommandReceipt.WriteDisposition.NOT_SENT); return result;
        }
        long revision = promptRevision.getAsLong();
        BooleanSupplier permitted = () -> isCurrent() && revision == promptRevision.getAsLong();
        boolean queued = panel.emitSessionOperationText(command, permitted, bytes -> attempt.input.writeSnippet(attempt.handle, bytes,
                lease, key.token() + "/" + key.revision() + "/" + phase, permitted, result::complete));
        if (!queued) result.complete(CommandReceipt.WriteDisposition.NOT_SENT);
        return result;
    }
    @Override public void invalidate() { lease.invalidate(); }
    @Override public synchronized void close() {
        if (closed) return;
        closed = true; lease.close();
        Runnable cleanup = () -> { removeListener.run(); released.run(); changed.run(); };
        if (javax.swing.SwingUtilities.isEventDispatchThread()) cleanup.run();
        else javax.swing.SwingUtilities.invokeLater(cleanup);
    }
}
