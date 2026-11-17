package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.session.CommandReceipt.WriteDisposition;
import cz.auderis.audatty.mcp.api.McpCommandEvidence;
import cz.auderis.audatty.mcp.api.McpWatch;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;

import javax.swing.SwingUtilities;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Correlates guarded writes with observed shell markers and bounded evidence anchors. */
final class SessionCommandTracking {
    private final CommandRanges commandRanges = new CommandRanges();
    private final LinkedHashMap<String, CommandRanges.Block> mcpEvidenceAnchors = new LinkedHashMap<>();
    private final LongSupplier monotonicNanos;
    private final Supplier<String> sessionId;
    private volatile long evidenceEpoch;
    private volatile Predicate<String> completedCommand = ignored -> false;
    private Consumer<McpWatch.Event> watchEvents = ignored -> {};
    private String watchedCommandId;
    private PendingMcpCommand pendingMcpCommand;
    private PendingMcpCommand runningMcpCommand;

    SessionCommandTracking(LongSupplier monotonicNanos, Supplier<String> sessionId) {
        this.monotonicNanos = monotonicNanos;
        this.sessionId = sessionId;
    }

    void setWatchEvents(Consumer<McpWatch.Event> listener) {
        watchEvents = listener;
    }

    String watchedCommandId() {
        return watchedCommandId;
    }

    void publishWatch(McpWatch.Kind kind, String source, String confidence, boolean attachEvidence) {
        if (watchedCommandId == null) return;
        var ref = attachEvidence ? new McpCommandEvidence.Ref(sessionId.get(), watchedCommandId, "") : null;
        watchEvents.accept(new McpWatch.Event(0, watchedCommandId, kind, Instant.now(), source, confidence, ref));
    }

    void observe(TerminalSemanticEvent event) {
        var anchor = commandRanges.observe(event, Instant.now());
        String marker = event.attributes().get("marker");
        if ("C".equals(marker)) {
            runningMcpCommand = pendingMcpCommand != null && pendingMcpCommand.admittedAt().get() != Long.MIN_VALUE
                    && !pendingMcpCommand.expired(monotonicNanos.getAsLong()) ? pendingMcpCommand : null;
            pendingMcpCommand = null;
            if (runningMcpCommand != null) runningMcpCommand.receipt().started();
            watchedCommandId = runningMcpCommand == null ? UUID.randomUUID().toString()
                    : runningMcpCommand.captureEpoch() == evidenceEpoch ? runningMcpCommand.id() : null;
        } else if ("D".equals(marker)) {
            if (watchedCommandId != null) {
                var watchId = watchedCommandId;
                anchor.ifPresent(block -> {
                    mcpEvidenceAnchors.put(watchId, block);
                    if (mcpEvidenceAnchors.size() > 32) mcpEvidenceAnchors.pollFirstEntry();
                });
                publishWatch(McpWatch.Kind.COMPLETED,
                        "OSC133", anchor.isPresent() ? "MEDIUM" : "LOW", anchor.isPresent());
                watchedCommandId = null;
            }
            if (runningMcpCommand == null) return;
            var completed = runningMcpCommand;
            runningMcpCommand = null;
            String rawStatus = event.attributes().getOrDefault("parameters", "").split(";", 2)[0];
            try {
                int status = Integer.parseInt(rawStatus);
                completed.receipt().completed(status, anchor.map(CommandRanges.Block::completedAt).orElseGet(Instant::now));
            } catch (NumberFormatException ignored) {
                // Missing or malformed status has no correlated completion.
            }
        } else if ("A".equals(marker)) {
            watchedCommandId = null;
            pendingMcpCommand = null;
            runningMcpCommand = null;
        }
    }

    boolean hasUnsettledCommand() {
        return pendingMcpCommand != null || runningMcpCommand != null;
    }

    void invalidateCommand() {
        pendingMcpCommand = null;
        runningMcpCommand = null;
    }

    void resetRanges() {
        commandRanges.reset();
    }

    void clearAttemptEvidence() {
        invalidateCommand();
        mcpEvidenceAnchors.clear();
    }

    void restartCapture() {
        commandRanges.reset();
        mcpEvidenceAnchors.clear();
        watchedCommandId = null;
        advanceEvidenceEpoch();
    }

    void disconnected() {
        publishWatch(McpWatch.Kind.DISCONNECTED, "SSH_CHANNEL", "HIGH", false);
        watchedCommandId = null;
    }

    long evidenceEpoch() {
        return evidenceEpoch;
    }

    void advanceEvidenceEpoch() {
        evidenceEpoch++;
    }

    void setCompletedCommandLookup(Predicate<String> lookup) {
        completedCommand = lookup;
    }

    List<CommandRanges.Block> ranges() {
        return commandRanges.snapshot();
    }

    Optional<CommandRanges.Block> commandOutputAnchor(String operationId) {
        return Optional.ofNullable(mcpEvidenceAnchors.get(operationId));
    }

    boolean hasEvidenceAnchor(String operationId) {
        return mcpEvidenceAnchors.containsKey(operationId);
    }

    boolean commandOutputRangeUnavailable(String operationId, TerminalScreen screen) {
        var block = mcpEvidenceAnchors.get(operationId);
        return block == null ? completedCommand.test(operationId) : !CommandRanges.available(screen, block);
    }

    Optional<String> evidenceOperationId(CommandRanges.Block block) {
        return mcpEvidenceAnchors.entrySet().stream().filter(entry -> entry.getValue() == block)
                .map(Map.Entry::getKey).findFirst();
    }

    boolean enqueue(byte[] bytes, String operationId, BooleanSupplier permitted, CommandReceipt receipt,
                    Consumer<Boolean> completed, CommandWrite write) {
        if (pendingMcpCommand != null && pendingMcpCommand.expired(monotonicNanos.getAsLong())) {
            pendingMcpCommand = null;
        }
        if (!permitted.getAsBoolean() || pendingMcpCommand != null || runningMcpCommand != null) {
            return false;
        }
        var pending = new PendingMcpCommand(operationId, receipt, new AtomicLong(Long.MIN_VALUE), evidenceEpoch);
        pendingMcpCommand = pending;
        boolean accepted = write.enqueue(bytes, permitted,
                () -> {
                    receipt.enteringWrite();
                    pending.admittedAt().set(monotonicNanos.getAsLong());
                }, disposition -> {
                    receipt.written(disposition);
                    if (disposition == WriteDisposition.NOT_SENT) {
                        SwingUtilities.invokeLater(() -> {
                            if (pendingMcpCommand == pending) pendingMcpCommand = null;
                        });
                    }
                    completed.accept(disposition == WriteDisposition.SENT);
                });
        if (!accepted) pendingMcpCommand = null;
        return accepted;
    }

    @FunctionalInterface
    interface CommandWrite {
        boolean enqueue(byte[] bytes, BooleanSupplier permitted, Runnable entering, Consumer<WriteDisposition> completed);
    }

    private record PendingMcpCommand(String id, CommandReceipt receipt, AtomicLong admittedAt, long captureEpoch) {
        boolean expired(long now) {
            long admission = admittedAt.get();
            return admission != Long.MIN_VALUE && now - admission >= TimeUnit.SECONDS.toNanos(10);
        }
    }
}
