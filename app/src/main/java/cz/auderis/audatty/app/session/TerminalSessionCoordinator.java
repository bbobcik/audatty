package cz.auderis.audatty.app.session;

import com.google.inject.Inject;
import cz.auderis.audatty.app.diagnostics.RawCommunicationCaptureBuffer;
import cz.auderis.audatty.app.diagnostics.RawCommunicationPacketKind;
import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.app.diagnostics.UserDiagnosticMapper;
import cz.auderis.audatty.app.policy.DefaultTerminalFeaturePolicyService;
import cz.auderis.audatty.app.policy.SessionPolicyContext;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyDecision;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyOutcome;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyService;
import cz.auderis.audatty.app.semantic.DefaultSessionSemanticModel;
import cz.auderis.audatty.app.semantic.SessionFeaturePolicyState;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.app.semantic.SessionLocalActivityType;
import cz.auderis.audatty.app.semantic.SemanticObservation;
import cz.auderis.audatty.app.semantic.SessionSemanticStateSource;
import cz.auderis.audatty.app.session.CommandReceipt.WriteDisposition;
import cz.auderis.audatty.app.sftp.SftpTransferActivity;
import cz.auderis.audatty.ssh.SshAntiIdlePolicy;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshPortForwardingKind;
import cz.auderis.audatty.ssh.SshPortForwardingRule;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import cz.auderis.audatty.ssh.SshShellSessionEventType;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.terminal.core.ShellTimeoutSignal;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import cz.auderis.audatty.terminal.core.TerminalSemanticEventType;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.audatty.terminal.swing.TerminalHyperlinkActivation;
import cz.auderis.audatty.terminal.swing.TerminalInputListener;
import cz.auderis.audatty.terminal.swing.TerminalInputSource;
import lombok.extern.slf4j.Slf4j;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.time.Duration;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Provides terminal session coordinator behavior for desktop application code.
 */

@Slf4j
public class TerminalSessionCoordinator implements McpTerminalInputTarget, AutoCloseable {

    private final TerminalPanel terminalPanel;
    private final SshShellSessionConnector connector;
    private final ScheduledExecutorService antiIdleExecutor;
    private final UserDiagnosticMapper diagnosticMapper;
    private final DefaultSessionSemanticModel semanticModel;
    private final CommandRanges commandRanges = new CommandRanges();
    private Consumer<cz.auderis.audatty.mcp.api.McpWatch.Event> watchEvents = ignored -> {};
    private String watchedCommandId;

    public void setWatchEvents(Consumer<cz.auderis.audatty.mcp.api.McpWatch.Event> listener) {
        watchEvents = listener;
    }

    public String watchedCommandId() { return watchedCommandId; }

    private void publishWatch(cz.auderis.audatty.mcp.api.McpWatch.Kind kind, String source, String confidence,
                              boolean attachEvidence) {
        if (watchedCommandId == null) return;
        var ref = attachEvidence
                ? new cz.auderis.audatty.mcp.api.McpCommandEvidence.Ref(timeoutSessionId(), watchedCommandId, "") : null;
        watchEvents.accept(new cz.auderis.audatty.mcp.api.McpWatch.Event(0, watchedCommandId, kind,
                java.time.Instant.now(), source, confidence, ref));
    }
    private final java.util.LinkedHashMap<String, CommandRanges.Block> mcpEvidenceAnchors = new java.util.LinkedHashMap<>();
    private final TmuxTimeoutControl tmuxTimeout;
    private ShellTimeoutProtection inputBlockOwner;
    private String retiredTimeoutDiagnostic = "";
    private ShellTimeoutSettings timeoutSettings = ShellTimeoutSettings.defaults();
    private final long timeoutClockOrigin;
    private PendingMcpCommand pendingMcpCommand;
    private PendingMcpCommand runningMcpCommand;
    private volatile java.util.function.Predicate<String> completedCommand = ignored -> false;

    private record PendingMcpCommand(String id, CommandReceipt receipt,
                                     java.util.concurrent.atomic.AtomicLong admittedAt, long captureEpoch) {
        boolean expired(long now) {
            long admission = admittedAt.get();
            return admission != Long.MIN_VALUE && now - admission >= TimeUnit.SECONDS.toNanos(10);
        }
    }
    private final TerminalFeaturePolicyService terminalFeaturePolicyService;
    private final RawCommunicationCaptureBuffer rawCommunicationCapture;
    private SessionConnectionAttempt captureAttempt;
    private SessionConnectionAttempt sensitiveAttempt;
    private final LongSupplier monotonicNanos;
    private final SessionAttentionWatch attentionWatch;
    private Consumer<SessionAttentionWatch.Alert> attentionAlert = _ -> {};
    private final Set<SessionConnectionAttempt> attempts = new HashSet<>();
    private final CompletableFuture<Void> disposal = new CompletableFuture<>();
    private final Set<String> failedForwardingRules = new HashSet<>();
    private Exception cleanupFailure;
    private volatile long connectionAttemptsStarted;
    private volatile long stagedPromptRevision;
    private volatile boolean evidenceTerminalSensitive;
    private volatile long evidenceEpoch;
    private volatile long captureOpenedFor;
    private volatile boolean closed;
    private volatile ExecutionContext.Environment environment = ExecutionContext.Environment.UNSPECIFIED;
    private volatile SessionConnectionAttempt currentAttempt;
    private volatile SshConnectionParameters reconnectParameters;
    private volatile ScheduledFuture<?> antiIdleTask;
    private volatile Consumer<TerminalSessionStatus> statusConsumer = ignored -> {
    };
    private volatile Consumer<UserDiagnostic> diagnosticConsumer = ignored -> {
    };
    private volatile TerminalClipboardRequestHandler clipboardRequestHandler = TerminalClipboardRequestHandler.DENY;
    // Parser and prompt callbacks both run on the EDT; hold the slot through any modal event loop.
    private boolean clipboardApprovalPending;
    private volatile SshConnectionState currentState = SshConnectionState.DISCONNECTED;
    private volatile boolean lastAlternateScreen;

    @Inject
    public TerminalSessionCoordinator(TerminalPanel terminalPanel, SshShellSessionConnector connector) {
        this(terminalPanel, connector, new DefaultTerminalFeaturePolicyService());
    }

    public TerminalSessionCoordinator(
            TerminalPanel terminalPanel,
            SshShellSessionConnector connector,
            TerminalFeaturePolicyService terminalFeaturePolicyService
    ) {
        this(terminalPanel, connector, terminalFeaturePolicyService, System::nanoTime);
    }

    TerminalSessionCoordinator(TerminalPanel terminalPanel, SshShellSessionConnector connector,
                               TerminalFeaturePolicyService terminalFeaturePolicyService, LongSupplier monotonicNanos) {
        this(terminalPanel, connector, terminalFeaturePolicyService, monotonicNanos, new TmuxTimeoutControl());
    }

    TerminalSessionCoordinator(TerminalPanel terminalPanel, SshShellSessionConnector connector,
                               TerminalFeaturePolicyService terminalFeaturePolicyService, LongSupplier monotonicNanos,
                               TmuxTimeoutControl tmuxTimeout) {
        this.terminalPanel = terminalPanel;
        this.connector = connector;
        this.tmuxTimeout = tmuxTimeout;
        this.monotonicNanos = monotonicNanos;
        this.attentionWatch = new SessionAttentionWatch(monotonicNanos, alert -> attentionAlert.accept(alert));
        this.timeoutClockOrigin = monotonicNanos.getAsLong();
        this.diagnosticMapper = new UserDiagnosticMapper();
        this.semanticModel = new DefaultSessionSemanticModel();
        this.terminalFeaturePolicyService = terminalFeaturePolicyService == null
                ? new DefaultTerminalFeaturePolicyService()
                : terminalFeaturePolicyService;
        this.rawCommunicationCapture = new RawCommunicationCaptureBuffer();
        terminalPanel.setPastePolicyEvaluator(context ->
                this.terminalFeaturePolicyService.decidePaste(executionContext().pasteContext(context)));
        terminalPanel.setPasteTargetGuard(() -> captureInputTarget());
        this.antiIdleExecutor = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual()
                                                                                 .name("audatty-anti-idle-", 0)
                                                                                 .factory());
        terminalPanel.addInputListener(new TerminalInputListener() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void onInput(byte[] bytes) {
                writeUserInput(TerminalInputSource.OTHER, bytes);
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void onInput(TerminalInputSource source, byte[] bytes) {
                writeUserInput(source, bytes);
            }

            @Override
            public boolean acceptInput(TerminalInputSource source, byte[] bytes) {
                return writeUserInput(source, bytes);
            }
        });
        terminalPanel.addSemanticEventListener(this::handleTerminalSemanticEvent);
        terminalPanel.addFocusStateListener(semanticModel::recordTerminalFocus);
        terminalPanel.addPasteActivityListener(activity -> semanticModel.recordLocalActivity(
                SessionLocalActivityType.PASTE,
                "terminal-panel",
                pasteActivityAttributes(activity)));
        terminalPanel.addSizeListener(size -> onEdt(() -> {
            semanticModel.recordTerminalSize(size);
            SessionConnectionAttempt attempt = currentAttempt;
            if (attempt != null && attempt.handle != null) {
                attempt.input.resize(attempt.handle, size);
            }
        }));
    }

    /**
     * Reports a failed queued write unless the session was already replaced or
     * closed.
     */
    private void handleWriteFailure(SessionConnectionAttempt attempt, IOException exception) {
        attempt.finish(() -> finishAttempt(attempt, diagnosticMapper.map(exception)), true);
    }

    /**
     * Handles the handle terminal semantic event event for the current state.
     */
    private void handleTerminalSemanticEvent(TerminalSemanticEvent event) {
        if (event.type() == TerminalSemanticEventType.NOTIFICATION_REQUEST) {
            attentionWatch.explicitNotification();
            return;
        }
        if (event.type() == TerminalSemanticEventType.SHELL_TIMEOUT) {
            if (currentState == SshConnectionState.CONNECTED) {
                var signal = ShellTimeoutSignal.fromEvent(event);
                if (!signal.direct() || !terminalPanel.alternateScreen()) {
                    var protection = currentProtection();
                    if (protection != null) protection.onSignal(signal);
                }
            }
            return;
        }
        if (event.type() == TerminalSemanticEventType.SHELL_INTEGRATION_MARKER
                || event.type() == TerminalSemanticEventType.CURRENT_DIRECTORY) {
            stagedPromptRevision++;
        }
        if (event.type() == TerminalSemanticEventType.SHELL_INTEGRATION_MARKER) {
            observeMcpCommand(event, commandRanges.observe(event, java.time.Instant.now()));
        }
        if (event.type() == TerminalSemanticEventType.CLIPBOARD_REQUEST) {
            TerminalSemanticEvent sanitizedEvent = sanitizedClipboardEvent(event);
            semanticModel.acceptTerminalEvent(sanitizedEvent);
            SessionPolicyContext context = SessionPolicyContext.from(semanticModel.snapshot());
            TerminalFeaturePolicyDecision decision = terminalFeaturePolicyService.decideClipboardRequest(sanitizedEvent, context);
            recordPolicyDecision(decision, sanitizedEvent, context);
            if (decision.outcome() == TerminalFeaturePolicyOutcome.ALLOW) {
                processClipboardRequest(event);
            }
        } else if (event.type() == TerminalSemanticEventType.HYPERLINK) {
            semanticModel.acceptTerminalEvent(event);
            SessionPolicyContext context = SessionPolicyContext.from(semanticModel.snapshot());
            recordPolicyDecision(terminalFeaturePolicyService.decideHyperlink(event, context), event, context);
        } else {
            semanticModel.acceptTerminalEvent(event);
        }
    }

    public void setShellTimeoutSettings(ShellTimeoutSettings policy) {
        var protection = currentProtection();
        if (!timeoutSettings.equals(policy) && protection != null) protection.settingsChanged();
        timeoutSettings = policy;
    }

    public ShellTimeoutSettings shellTimeoutSettings() { return timeoutSettings; }

    public ShellTimeout.Warning shellTimeoutWarning() {
        var protection = currentProtection();
        return currentState == SshConnectionState.CONNECTED && protection != null
                ? protection.warning().orElse(null) : null;
    }

    public boolean shellHeld() {
        var protection = currentProtection();
        return currentState == SshConnectionState.CONNECTED && protection != null && protection.held();
    }

    private void acknowledgeShellTimeout() {
        var protection = currentProtection();
        if (protection != null) protection.acknowledge();
    }

    public void runAutomaticShellHold(boolean displaySleep) {
        if (canRequestShellHold()) currentProtection().automaticHold(displaySleep);
    }

    public boolean canHoldShell() {
        return canRequestShellHold() && currentProtection().canHold();
    }

    public void holdShell() {
        if (canRequestShellHold()) currentProtection().hold();
    }

    public String shellTimeoutDiagnostic() {
        var protection = currentProtection();
        return protection == null ? retiredTimeoutDiagnostic : protection.diagnostic();
    }

    private boolean canRequestShellHold() {
        var protection = currentProtection();
        return !closed && currentState == SshConnectionState.CONNECTED && protection != null
                && !protection.holding() && !clipboardApprovalPending && pendingMcpCommand == null && runningMcpCommand == null;
    }

    public long armedTmuxPanes() {
        var protection = currentProtection();
        return protection == null ? 0 : protection.armedPanes();
    }

    private void cancelTmuxProtection(SessionConnectionAttempt attempt, Runnable continuation) {
        if (attempt == null) continuation.run();
        else attempt.timeoutProtection.cancel(continuation);
    }

    private ShellTimeoutProtection currentProtection() {
        var attempt = currentAttempt;
        return attempt == null ? null : attempt.timeoutProtection;
    }

    private boolean holdActive() {
        var protection = currentProtection();
        return protection != null && protection.holding();
    }

    private void setTimeoutInputBlocked(ShellTimeoutProtection owner, boolean blocked) {
        if (blocked) {
            inputBlockOwner = owner;
            terminalPanel.setLocalInputBlocked(true);
        } else if (inputBlockOwner == owner) {
            inputBlockOwner = null;
            terminalPanel.setLocalInputBlocked(false);
        }
    }

    private void retireTimeoutProtection(SessionConnectionAttempt attempt) {
        attempt.timeoutProtection.connectionClosed();
        retiredTimeoutDiagnostic = attempt.timeoutProtection.diagnostic();
    }

    private String timeoutSessionId() {
        return semanticModel.snapshot().identity().map(SessionIdentity::sessionId).orElse("");
    }

    public List<CommandRanges.Block> commandRanges() {
        return commandRanges.snapshot();
    }

    /** Screen rows and frozen selections can outlive the attempt that produced them. */
    public boolean terminalEvidenceAvailable() {
        return connectionAttemptsStarted > 0 && !evidenceTerminalSensitive
                && (connectionAttemptsStarted == 1 || captureOpenedFor == connectionAttemptsStarted);
    }

    public Object verifiedSftpAttempt() {
        SessionConnectionAttempt attempt = currentAttempt;
        if (attempt == null || attempt.terminalSignalled() || currentState != SshConnectionState.CONNECTED) return null;
        var binding = executionContext().binding().orElse(null);
        return currentAttempt == attempt && binding != null && binding.routeName().isBlank()
                && binding.verifiedPath().size() == 1 ? attempt : null;
    }

    public BooleanSupplier captureEvidenceTarget() {
        long expected = evidenceEpoch;
        return () -> !closed && expected == evidenceEpoch;
    }

    public boolean canStartFreshEvidenceCapture() {
        return connectionAttemptsStarted > 1 && !terminalEvidenceAvailable() && !evidenceTerminalSensitive
                && !terminalPanel.alternateScreen() && captureInputTarget().getAsBoolean()
                && executionContext().binding().isPresent();
    }

    public boolean startFreshEvidenceCapture(BooleanSupplier originalAttempt) {
        return withCurrentAttempt(() -> {
            if (!originalAttempt.getAsBoolean() || !canStartFreshEvidenceCapture()) return false;
            currentAttempt.output.renderBeforeCaptureClear();
            if (!originalAttempt.getAsBoolean() || !canStartFreshEvidenceCapture()) return false;
            terminalPanel.clearCaptureContents();
            commandRanges.reset();
            mcpEvidenceAnchors.clear();
            watchedCommandId = null;
            evidenceEpoch++;
            captureOpenedFor = connectionAttemptsStarted;
            return true;
        });
    }

    java.util.Optional<CommandRanges.Block> commandOutputAnchor(String operationId) {
        return java.util.Optional.ofNullable(mcpEvidenceAnchors.get(operationId));
    }

    public boolean hasEvidenceAnchor(String operationId) {
        return withCurrentAttempt(() -> mcpEvidenceAnchors.containsKey(operationId));
    }

    public boolean commandOutputRangeUnavailable(String operationId) {
        return withCurrentAttempt(() -> {
            var block = mcpEvidenceAnchors.get(operationId);
            return block == null ? completedCommand.test(operationId)
                    : !CommandRanges.available(terminalPanel.screen(), block);
        });
    }

    public java.util.Optional<String> evidenceOperationId(CommandRanges.Block block) {
        return mcpEvidenceAnchors.entrySet().stream().filter(entry -> entry.getValue() == block)
                .map(Map.Entry::getKey).findFirst();
    }

    private void observeMcpCommand(TerminalSemanticEvent event, java.util.Optional<CommandRanges.Block> anchor) {
        String marker = event.attributes().get("marker");
        if ("C".equals(marker)) {
            runningMcpCommand = pendingMcpCommand != null && pendingMcpCommand.admittedAt().get() != Long.MIN_VALUE
                    && !pendingMcpCommand.expired(monotonicNanos.getAsLong()) ? pendingMcpCommand : null;
            pendingMcpCommand = null;
            if (runningMcpCommand != null) runningMcpCommand.receipt().started();
            watchedCommandId = runningMcpCommand == null ? java.util.UUID.randomUUID().toString()
                    : runningMcpCommand.captureEpoch() == evidenceEpoch ? runningMcpCommand.id() : null;
        } else if ("D".equals(marker)) {
            if (watchedCommandId != null) {
                var watchId = watchedCommandId;
                anchor.ifPresent(block -> {
                    mcpEvidenceAnchors.put(watchId, block);
                    if (mcpEvidenceAnchors.size() > 32) mcpEvidenceAnchors.pollFirstEntry();
                });
                publishWatch(cz.auderis.audatty.mcp.api.McpWatch.Kind.COMPLETED,
                        "OSC133", anchor.isPresent() ? "MEDIUM" : "LOW", anchor.isPresent());
                watchedCommandId = null;
            }
            if (runningMcpCommand == null) return;
            var completed = runningMcpCommand;
            runningMcpCommand = null;
            String rawStatus = event.attributes().getOrDefault("parameters", "").split(";", 2)[0];
            try {
                int status = Integer.parseInt(rawStatus);
                completed.receipt().completed(status, anchor.map(CommandRanges.Block::completedAt).orElseGet(java.time.Instant::now));
            } catch (NumberFormatException ignored) {
                // Missing or malformed status has no correlated completion.
            }
        } else if ("A".equals(marker)) {
            watchedCommandId = null;
            pendingMcpCommand = null;
            runningMcpCommand = null;
        }
    }

    /**
     * Updates the set status consumer value.
     */
    public void setStatusConsumer(Consumer<TerminalSessionStatus> statusConsumer) {
        this.statusConsumer = statusConsumer == null ? ignored -> {
        } : statusConsumer;
    }

    /**
     * Updates the set diagnostic consumer value.
     */
    public void setDiagnosticConsumer(Consumer<UserDiagnostic> diagnosticConsumer) {
        this.diagnosticConsumer = diagnosticConsumer == null ? ignored -> {
        } : diagnosticConsumer;
    }

    public void setClipboardRequestHandler(TerminalClipboardRequestHandler clipboardRequestHandler) {
        this.clipboardRequestHandler = clipboardRequestHandler == null
                ? TerminalClipboardRequestHandler.DENY
                : clipboardRequestHandler;
    }

    /**
     * Handles the semantic state source operation.
     */
    public SessionSemanticStateSource semanticStateSource() {
        return semanticModel;
    }

    /**
     * Returns the live raw communication capture owned by this session.
     */
    public RawCommunicationCaptureBuffer rawCommunicationCapture() {
        return rawCommunicationCapture;
    }

    public boolean beginRawCapture() {
        SessionConnectionAttempt attempt = currentAttempt;
        if (attempt == null || attempt == sensitiveAttempt || !captureInputTarget().getAsBoolean()) {
            return false;
        }
        rawCommunicationCapture.clear();
        captureAttempt = attempt;
        return true;
    }

    public void endRawCapture() {
        captureAttempt = null;
        rawCommunicationCapture.clear();
    }

    public boolean isRawCaptureActive() {
        return captureAttempt != null;
    }

    int outputHighWaterBytes() {
        return currentAttempt == null ? 0 : currentAttempt.output.highWaterBytes();
    }

    /**
     * Records the record identity observation for diagnostics and semantic state.
     */
    public void recordIdentity(SessionIdentity identity) {
        semanticModel.recordIdentity(identity);
    }

    /**
     * Records the record session started observation for diagnostics and semantic state.
     */
    public void recordSessionStarted(boolean selected) {
        semanticModel.recordSessionStarted(selected);
    }

    /**
     * Records the record selected observation for diagnostics and semantic state.
     */
    public void recordSelected(boolean selected) {
        semanticModel.recordSelected(selected);
    }

    /**
     * Records the record parser plugin observation for diagnostics and semantic state.
     */
    public void recordParserPlugin(String parserPluginId) {
        semanticModel.recordParserPlugin(parserPluginId);
    }

    /**
     * Records the record terminal identity observation for diagnostics and semantic state.
     */
    public void recordTerminalIdentity(String term, List<String> environmentVariableNames) {
        semanticModel.recordTerminalIdentity(term, environmentVariableNames);
    }

    /**
     * Records the record feature policy observation for diagnostics and semantic state.
     */
    public void recordFeaturePolicy(SessionFeaturePolicyState featurePolicy) {
        semanticModel.recordFeaturePolicy(featurePolicy);
    }

    /**
     * Records the record special key mode observation for diagnostics and semantic state.
     */
    public void recordSpecialKeyMode(boolean specialKeysSentToServer) {
        semanticModel.recordSpecialKeyMode(specialKeysSentToServer);
    }

    /**
     * Records the record heuristic observations observation for diagnostics and semantic state.
     */
    public void recordHeuristicObservations(List<SemanticObservation> observations) {
        semanticModel.recordHeuristicObservations(observations);
    }

    /**
     * Handles the connect operation.
     */
    public void connect(SshConnectionParameters parameters) {
        onEdt(() -> startAttempt(parameters, false));
    }

    private void startAttempt(SshConnectionParameters parameters, boolean automaticResume) {
        if (!canConnect()) {
            return;
        }
        if (connectionAttemptsStarted > 0) {
            terminalPanel.resetConnectionState();
            commandRanges.reset();
            semanticModel.resetShellObservations();
            pendingMcpCommand = null;
            runningMcpCommand = null;
            mcpEvidenceAnchors.clear();
        }
        endRawCapture();
        sensitiveAttempt = null;
        evidenceTerminalSensitive = false;
        evidenceEpoch++;
        connectionAttemptsStarted++;
        SessionConnectionAttempt attempt = new SessionConnectionAttempt(
                this::applyOutput, this::publishOutputState, this::handleWriteFailure, automaticResume);
        retiredTimeoutDiagnostic = "";
        attempt.timeoutProtection = new ShellTimeoutProtection(attempt, tmuxTimeout, new ShellTimeoutProtection.Desktop() {
            @Override public ShellTimeoutSettings settings() { return timeoutSettings; }
            @Override public boolean current(SessionConnectionAttempt candidate) { return currentAttempt == candidate; }
            @Override public boolean alternateScreen() { return terminalPanel.alternateScreen(); }
            @Override public long nanoTime() { return monotonicNanos.getAsLong(); }
            @Override public long clockOrigin() { return timeoutClockOrigin; }
            @Override public String sessionId() { return timeoutSessionId(); }
            @Override public void inputBlocked(ShellTimeoutProtection owner, boolean blocked) { setTimeoutInputBlocked(owner, blocked); }
        });
        currentAttempt = attempt;
        attentionWatch.reset();
        attempts.add(attempt);
        attempt.disposed.whenComplete((_, failure) -> SwingUtilities.invokeLater(() -> onDisposed(attempt, failure)));
        // Only the connector worker receives credentials. Its EDT handoff captures
        // key-only reconnect data and policy metadata.
        SshConnectionParameters reusable = reconnectableParameters(parameters);
        ForwardingSummary forwarding = ForwardingSummary.from(parameters.portForwardingRules());
        SshAntiIdlePolicy antiIdle = parameters.antiIdlePolicy();
        TerminalSize initialSize = terminalPanel.currentTerminalSize();
        semanticModel.recordTerminalSize(initialSize);
        semanticModel.setRemoteHost(parameters.host());
        failedForwardingRules.clear();
        reportStatus(SshConnectionState.CONNECTING, automaticResume ? "Reconnecting after system sleep…" : "CONNECTING");
        attempt.start(connector, parameters, initialSize, event -> handleEvent(attempt, event),
                session -> installHandle(attempt, session, initialSize, reusable, forwarding, antiIdle),
                failure -> connectFailed(attempt, failure));
    }

    private void installHandle(SessionConnectionAttempt attempt, SshShellSession session, TerminalSize initialSize,
                               SshConnectionParameters reusable, ForwardingSummary forwarding, SshAntiIdlePolicy antiIdle) {
        if (attempt != currentAttempt) {
            return;
        }
        attempt.handle = session;
        attempt.verifiedBinding = session.connectionBinding();
        reconnectParameters = reusable;
        if (attempt.output.open() && attempt.publishIfLive()) {
            TerminalSize currentSize = terminalPanel.currentTerminalSize();
            if (!initialSize.equals(currentSize)) {
                attempt.input.resize(session, currentSize);
            }
            recordPortForwardingActivity(forwarding);
            startAntiIdle(attempt, antiIdle);
            if (!attempt.terminalSignalled()) {
                reportStatus(SshConnectionState.CONNECTED, "CONNECTED");
            }
        }
    }

    private void connectFailed(SessionConnectionAttempt attempt, Exception failure) {
        if (attempt != currentAttempt) {
            return;
        }
        attempt.finish(() -> finishAttempt(attempt, diagnosticMapper.map(failure)), true);
        attempt.output.open();
    }

    /**
     * Handles the reconnect operation.
     */
    public void reconnect() {
        reconnect(() -> true);
    }

    public void reconnect(BooleanSupplier permitted) {
        onEdt(() -> reconnectOnEdt(permitted));
    }

    private void reconnectOnEdt(BooleanSupplier permitted) {
        SshConnectionParameters parameters = reconnectParameters;
        if (parameters == null || !canReconnect() || !permitted.getAsBoolean()) {
            log.debug("SSH reconnect requested without suitable previous connection");
            return;
        }
        semanticModel.recordReconnectRequested();
        if (currentAttempt == null) {
            startAttempt(parameters, false);
            return;
        }
        disconnectAttempt(false).thenAccept(disconnected -> {
            if (disconnected && permitted.getAsBoolean()) {
                startAttempt(parameters, false);
            }
        });
    }

    /**
     * Returns whether can reconnect is true for the current state.
     */
    public boolean canReconnect() {
        return !closed && reconnectParameters != null
                && currentState != SshConnectionState.CONNECTING
                && currentState != SshConnectionState.DISCONNECTING;
    }

    /**
     * Returns whether can connect is true for the current state.
     */
    public boolean canConnect() {
        return !closed && currentState != SshConnectionState.CONNECTING
                && currentState != SshConnectionState.DISCONNECTING
                && currentState != SshConnectionState.CONNECTED;
    }

    /**
     * Returns whether can disconnect is true for the current state.
     */
    public boolean canDisconnect() {
        return !closed && currentState == SshConnectionState.CONNECTED;
    }

    public boolean hasPendingCleanup() {
        return !attempts.isEmpty();
    }

    /**
     * Returns whether replay input sequence is true for the current state.
     */
    public boolean replayInputSequence(String text) {
        return replayInputSequence(text, false, () -> true);
    }

    public boolean replayInputSequence(String text, boolean enter, BooleanSupplier current) {
        return withCurrentAttempt(() -> replayInputSequenceOnEdt(text, enter, current));
    }

    public boolean submitEditorText(String text, boolean enter) {
        BooleanSupplier current = captureInputTarget();
        return withCurrentAttempt(() -> current.getAsBoolean() && terminalPanel.sendEditorText(text, enter));
    }

    private boolean replayInputSequenceOnEdt(String text, boolean enter, BooleanSupplier current) {
        boolean emitted = terminalPanel.emitPasteText(text, enter, current, bytes -> writeUserInput(TerminalInputSource.OTHER, bytes));
        if (emitted) {
            Map<String, String> attributes = new LinkedHashMap<>();
            attributes.put("characters", Integer.toString(text.length()));
            attributes.put("lines", Integer.toString(lineCount(text)));
            semanticModel.recordLocalActivity(SessionLocalActivityType.INPUT_SEQUENCE_REPLAY, "input-sequence", attributes);
        }
        return emitted;
    }

    /**
     * Coordinates the line count helper behavior for the surrounding workflow.
     */
    private int lineCount(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int lines = 1;
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (character == '\r') {
                lines++;
                if (index + 1 < text.length() && text.charAt(index + 1) == '\n') {
                    index++;
                }
            } else if (character == '\n') {
                lines++;
            }
        }
        return lines;
    }

    /**
     * Records the record sftp transfer activity observation for diagnostics and semantic state.
     */
    public void recordSftpTransferActivity(SftpTransferActivity activity) {
        if (activity == null) {
            return;
        }
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("direction", activity.direction());
        attributes.put("status", activity.status());
        attributes.put("overwrite", Boolean.toString(activity.overwrite()));
        attributes.put("transferredBytes", Long.toString(activity.transferredBytes()));
        attributes.put("totalBytes", Long.toString(activity.totalBytes()));
        semanticModel.recordLocalActivity(SessionLocalActivityType.SFTP_TRANSFER, "sftp-transfer", attributes);
    }

    /**
     * Records the record hyperlink activation observation for diagnostics and semantic state.
     */
    public void recordHyperlinkActivation(String outcome, String reason, TerminalHyperlinkActivation activation) {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("feature", "hyperlink");
        attributes.put("outcome", outcome == null ? "" : outcome);
        attributes.put("reason", reason == null ? "" : reason);
        attributes.put("scheme", hyperlinkScheme(activation));
        attributes.put("column", activation == null ? "-1" : Integer.toString(activation.column()));
        attributes.put("row", activation == null ? "-1" : Integer.toString(activation.row()));
        semanticModel.recordLocalActivity(SessionLocalActivityType.POLICY_DECISION, "hyperlink-activation", attributes);
    }

    /**
     * Coordinates the hyperlink scheme helper behavior for the surrounding workflow.
     */
    private String hyperlinkScheme(TerminalHyperlinkActivation activation) {
        if (activation == null || activation.uri()
                                            .isBlank()) {
            return "";
        }
        int delimiter = activation.uri()
                                  .indexOf(':');
        if (delimiter <= 0) {
            return "";
        }
        return activation.uri()
                         .substring(0, delimiter)
                         .toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Coordinates the process clipboard request helper behavior for the surrounding workflow.
     */
    private void processClipboardRequest(TerminalSemanticEvent event) {
        SessionConnectionAttempt attempt = currentAttempt;
        if (attempt == null || attempt.terminalSignalled()) {
            return;
        }
        String encodedPayload = event.attributes()
                                     .getOrDefault("encodedPayload", "");
        if (clipboardApprovalPending) {
            recordClipboardRequestActivity("DENY", "clipboard.remote-write.approval-pending",
                    new TerminalClipboardRequest(event.attributes().get("selection"), "", encodedPayload.length()));
            return;
        }
        try {
            String text = new String(Base64.getDecoder()
                                           .decode(encodedPayload), StandardCharsets.UTF_8);
            TerminalClipboardRequest request = new TerminalClipboardRequest(
                    event.attributes()
                         .getOrDefault("selection", ""),
                    text,
                    parseInteger(event.attributes()
                                      .get("encodedBytes")));
            // Never enter a modal Swing loop inside the parser: another attempt may start there.
            clipboardApprovalPending = true;
            SwingUtilities.invokeLater(() -> {
                try {
                    approveClipboardRequest(attempt, request);
                } finally {
                    clipboardApprovalPending = false;
                }
            });
        } catch (IllegalArgumentException exception) {
            recordClipboardRequestActivity(
                    "DENY",
                    "clipboard.remote-write.invalid-base64",
                    new TerminalClipboardRequest(
                            event.attributes()
                                 .getOrDefault("selection", ""),
                            "",
                            parseInteger(event.attributes()
                                              .get("encodedBytes"))));
        }
    }

    private void approveClipboardRequest(SessionConnectionAttempt attempt, TerminalClipboardRequest request) {
        BooleanSupplier isCurrent = () -> attempt == currentAttempt && !attempt.terminalSignalled();
        if (!isCurrent.getAsBoolean()) {
            return;
        }
        boolean approved = clipboardRequestHandler.approve(request, isCurrent);
        if (isCurrent.getAsBoolean()) {
            recordClipboardRequestActivity(
                    approved ? "ALLOW" : "DENY",
                    approved ? "clipboard.remote-write.approved" : "clipboard.remote-write.rejected",
                    request);
        }
    }

    /**
     * Coordinates the sanitized clipboard event helper behavior for the surrounding workflow.
     */
    private TerminalSemanticEvent sanitizedClipboardEvent(TerminalSemanticEvent event) {
        return TerminalSemanticEvent.clipboardRequest(
                event.payloadBytes(),
                event.attributes()
                     .getOrDefault("selection", ""),
                parseInteger(event.attributes()
                                  .get("encodedBytes")));
    }

    /**
     * Records the record clipboard request activity observation for diagnostics and semantic state.
     */
    private void recordClipboardRequestActivity(String outcome, String reason, TerminalClipboardRequest request) {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("feature", "clipboard");
        attributes.put("outcome", outcome);
        attributes.put("reason", reason);
        attributes.put("selection", request.selection());
        attributes.put("encodedBytes", Integer.toString(request.encodedBytes()));
        attributes.put("characters", Integer.toString(request.characterCount()));
        attributes.put("lines", Integer.toString(request.lineCount()));
        semanticModel.recordLocalActivity(SessionLocalActivityType.POLICY_DECISION, "clipboard-request", attributes);
    }

    /**
     * Handles the disconnect operation.
     */
    public void disconnect() {
        onEdt(() -> disconnectAttempt(false));
    }

    record SleepSuspension(long generation, boolean wasConnected, CompletionStage<Boolean> disconnected) {}

    SleepSuspension suspendForSleep() {
        if (closed || currentAttempt == null) return null;
        boolean wasConnected = currentState == SshConnectionState.CONNECTED && !currentAttempt.terminalSignalled();
        return new SleepSuspension(connectionAttemptsStarted, wasConnected, disconnectAttempt(true));
    }

    void resumeAfterSleep(SleepSuspension suspension, BooleanSupplier permitted) {
        afterSleep(suspension, permitted, () -> {
            if (reconnectParameters == null) {
                String recovery = "Automatic reconnect needs a direct SSH key login. Open the session manually.";
                log.info("SSH wake reconnect skipped reason=INTERACTIVE_CONNECTION_REQUIRED. {}", recovery);
                reportStatus(SshConnectionState.DISCONNECTED, recovery);
                return;
            }
            semanticModel.recordReconnectRequested();
            startAttempt(reconnectParameters, true);
        });
    }

    void reportWakeSkipped(SleepSuspension suspension, BooleanSupplier permitted, String recovery) {
        afterSleep(suspension, permitted, () -> reportStatus(SshConnectionState.DISCONNECTED, recovery));
    }

    private void afterSleep(SleepSuspension suspension, BooleanSupplier permitted, Runnable action) {
        if (!suspension.wasConnected()) return;
        suspension.disconnected().thenAccept(disconnected -> {
            if (disconnected && permitted.getAsBoolean() && !closed && currentState == SshConnectionState.DISCONNECTED
                    && suspension.generation() == connectionAttemptsStarted) action.run();
        });
    }

    private CompletionStage<Boolean> disconnectAttempt(boolean forSleep) {
        SessionConnectionAttempt attempt = currentAttempt;
        if (attempt == null) {
            return CompletableFuture.completedFuture(false);
        }
        retireTimeoutProtection(attempt);
        currentAttempt = null;
        endRawCapture();
        sensitiveAttempt = null;
        stopAntiIdle();
        reportStatus(SshConnectionState.DISCONNECTING, "DISCONNECTING");
        var disconnected = new CompletableFuture<Boolean>();
        attempt.disposed.whenComplete((_, failure) -> SwingUtilities.invokeLater(() -> {
            if (closed) {
                disconnected.complete(false);
            } else if (failure == null) {
                reportStatus(SshConnectionState.DISCONNECTED, forSleep ? "Disconnected for system sleep" : "DISCONNECTED");
                disconnected.complete(true);
            } else {
                publishFailure(diagnosticMapper.mapMessage("SSH transport cleanup failed"), forSleep);
                disconnected.complete(false);
            }
        }));
        var stop = (Runnable) () -> {
            attempt.handle = null;
            attempt.stop();
        };
        if (forSleep) {
            attempt.timeoutProtection.forgetTmux();
            stop.run();
        } else {
            long retiredGeneration = connectionAttemptsStarted;
            cancelTmuxProtection(attempt, () -> {
                if (currentAttempt == null && connectionAttemptsStarted == retiredGeneration) {
                    retiredTimeoutDiagnostic = attempt.timeoutProtection.diagnostic();
                }
                stop.run();
            });
        }
        return disconnected;
    }

    /**
     * Stops the current attempt and rejects future ones.
     * {@link #closeAsync()} exposes completion for application shutdown.
     */
    @Override
    public void close() {
        closeAsync();
    }

    public CompletionStage<Void> closeAsync() {
        onEdt(() -> {
            if (closed) {
                return;
            }
            closed = true;
            endRawCapture();
            sensitiveAttempt = null;
            var lastAttempt = currentAttempt;
            if (lastAttempt != null) lastAttempt.timeoutProtection.shutdown();
            currentAttempt = null;
            reconnectParameters = null;
            stopAntiIdle();
            antiIdleExecutor.shutdownNow();
            attempts.stream().filter(attempt -> attempt != lastAttempt && !attempt.timeoutProtection.cancelling())
                    .forEach(SessionConnectionAttempt::stop);
            cancelTmuxProtection(lastAttempt, () -> {
                if (lastAttempt != null) {
                    lastAttempt.handle = null;
                    lastAttempt.stop();
                }
                tmuxTimeout.close();
                completeDisposal();
            });
        });
        return disposal.minimalCompletionStage();
    }

    private void onDisposed(SessionConnectionAttempt attempt, Throwable failure) {
        attempts.remove(attempt);
        if (failure != null) {
            log.warn("SSH attempt cleanup failed type={}", failure.getClass().getSimpleName());
            cleanupFailure = new IllegalStateException("An SSH transport did not finish cleanup", failure);
        }
        completeDisposal();
    }

    private void completeDisposal() {
        if (closed && attempts.isEmpty()) {
            currentState = SshConnectionState.DISCONNECTED;
            semanticModel.recordConnectionState(currentState.name());
            if (cleanupFailure == null) {
                disposal.complete(null);
            } else {
                disposal.completeExceptionally(cleanupFailure);
            }
        }
    }

    /**
     * Returns whether {@link #close()} was called.
     */
    public boolean isClosed() {
        return closed;
    }

    /**
     * Waits until previously queued terminal input was written to the session.
     */
    boolean awaitInputWritten(Duration timeout) {
        SessionConnectionAttempt attempt = currentAttempt;
        return attempt != null && attempt.input.awaitIdle(timeout);
    }

    /**
     * Coordinates the stop anti idle helper behavior for the surrounding workflow.
     */
    private void stopAntiIdle() {
        ScheduledFuture<?> task = antiIdleTask;
        if (task == null) {
            return;
        }
        task.cancel(false);
        antiIdleTask = null;
        log.info("SSH shell anti-idle stopped");
    }

    /**
     * Coordinates the report status helper behavior for the surrounding workflow.
     */
    private void reportStatus(SshConnectionState state, String message) {
        semanticModel.recordConnectionState(state.name());
        lastAlternateScreen = terminalPanel.alternateScreen();
        semanticModel.recordAlternateScreen(lastAlternateScreen);
        currentState = state;
        statusConsumer.accept(new TerminalSessionStatus(state, message, lastAlternateScreen));
    }

    /**
     * Coordinates the report failure helper behavior for the surrounding workflow.
     */
    private void publishFailure(UserDiagnostic diagnostic, boolean background) {
        log.warn("SSH session failed diagnostic={}. {}", diagnostic.title(), diagnostic.safeLogMessage());
        reportStatus(SshConnectionState.FAILED, "FAILED: " + diagnostic.message());
        if (!background) reportDiagnostic(diagnostic);
    }

    private void reportDiagnostic(UserDiagnostic diagnostic) {
        diagnosticConsumer.accept(diagnostic);
    }

    private static void onEdt(Runnable work) {
        if (SwingUtilities.isEventDispatchThread()) {
            work.run();
        } else {
            SwingUtilities.invokeLater(work);
        }
    }

    private boolean withCurrentAttempt(Supplier<Boolean> work) {
        if (SwingUtilities.isEventDispatchThread()) {
            return work.get();
        }
        SessionConnectionAttempt expected = currentAttempt;
        if (expected == null) {
            return false;
        }
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        SwingUtilities.invokeLater(() -> {
            try {
                result.complete(currentAttempt == expected && work.get());
            } catch (RuntimeException | Error failure) {
                result.completeExceptionally(failure);
            }
        });
        return result.join();
    }

    /** Captures the target before showing UI that may allow another connection to start. */
    public final BooleanSupplier captureInputTarget() {
        SessionConnectionAttempt attempt = currentAttempt;
        boolean installed = attempt != null && currentState == SshConnectionState.CONNECTED;
        ExecutionContext.Environment acceptedEnvironment = environment;
        return () -> installed && attempt == currentAttempt && !attempt.terminalSignalled()
                && acceptedEnvironment == environment;
    }

    @Override
    public BooleanSupplier captureStagedCommandGuard() {
        var result = new java.util.concurrent.atomic.AtomicReference<BooleanSupplier>(() -> false);
        withCurrentAttempt(() -> {
            if (currentState != SshConnectionState.CONNECTED || terminalPanel.alternateScreen()
                    || executionContext().binding().isEmpty()
                    || semanticModel.snapshot().shellState() != cz.auderis.audatty.app.semantic.SessionShellState.PROMPT_IDLE) {
                return false;
            }
            long revision = stagedPromptRevision;
            var attempt = captureInputTarget();
            result.set(() -> attempt.getAsBoolean() && revision == stagedPromptRevision);
            return true;
        });
        return result.get();
    }

    public void setCompletedCommandLookup(java.util.function.Predicate<String> lookup) {
        completedCommand = lookup;
    }

    public CompletableFuture<Boolean> submitStagedCommand(String text, String operationId, BooleanSupplier permitted,
                                                   CommandReceipt receipt) {
        var written = new CompletableFuture<Boolean>();
        if (!queueMcpCommand(text, operationId, permitted, receipt, written::complete)) {
            receipt.written(WriteDisposition.NOT_SENT);
            written.complete(false);
        }
        return written;
    }

    private boolean queueMcpCommand(String text, String operationId, BooleanSupplier permitted,
                                    CommandReceipt receipt, Consumer<Boolean> completed) {
        return withCurrentAttempt(() -> terminalPanel.emitPasteText(text, true, permitted,
                PrintableCommand::isValid, bytes -> {
            if (pendingMcpCommand != null && pendingMcpCommand.expired(monotonicNanos.getAsLong())) {
                pendingMcpCommand = null;
            }
            if (!permitted.getAsBoolean() || pendingMcpCommand != null || runningMcpCommand != null) {
                return false;
            }
            var pending = new PendingMcpCommand(operationId, receipt, new java.util.concurrent.atomic.AtomicLong(Long.MIN_VALUE), evidenceEpoch);
            pendingMcpCommand = pending;
            boolean accepted = writeInputWithDisposition(bytes, true, RawCommunicationPacketKind.OUTGOING_OTHER, permitted,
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
        }));
    }

    public void setEnvironment(ExecutionContext.Environment environment) {
        this.environment = environment;
    }

    public SshConnectionParameters developmentJobParameters() {
        return reconnectParameters;
    }

    public ExecutionContext executionContext() {
        SessionConnectionAttempt attempt = currentAttempt;
        return new ExecutionContext(environment, attempt == null || attempt.terminalSignalled()
                ? java.util.Optional.empty() : attempt.verifiedBinding);
    }

    public java.util.Optional<SessionSudoApproval> desktopSudo() {
        var attempt = currentAttempt;
        return attempt == null ? java.util.Optional.empty() : java.util.Optional.ofNullable(attempt.desktopSudo)
                .filter(SessionSudoApproval::available);
    }

    public boolean enableDesktopSudo(cz.auderis.audatty.ssh.SshSudoCompanion.Activation activation,
                                     Runnable ready, Runnable changed, Consumer<String> diagnostic) {
        var attempt = currentAttempt;
        if (attempt == null || attempt.handle == null || !captureInputTarget().getAsBoolean()
                || desktopSudo().isPresent() || attempt.verifiedBinding.isEmpty()) return false;
        var approval = new SessionSudoApproval(attempt.verifiedBinding.orElseThrow(),
                () -> !attempt.terminalSignalled(), changed, diagnostic);
        attempt.desktopSudo = approval;
        approval.start(attempt.handle, activation, ready);
        changed.run();
        return true;
    }

    /**
     * Returns whether send sensitive text is true for the current state.
     */
    public boolean sendSensitiveText(char[] text) {
        return sendSensitiveText(text, false, captureInputTarget());
    }

    boolean sendSensitiveText(char[] text, BooleanSupplier isCurrent) {
        return sendSensitiveText(text, false, isCurrent);
    }

    public boolean sendSensitiveText(char[] text, boolean enter, BooleanSupplier isCurrent) {
        return sendSensitiveText(text, enter, isCurrent, () -> true, ignored -> {});
    }

    public boolean sendSensitiveText(char[] text, boolean enter, BooleanSupplier isCurrent,
                              BooleanSupplier permittedOnWriter, Consumer<Boolean> completed) {
        return withCurrentAttempt(() -> isCurrent.getAsBoolean()
                && sendSensitiveTextOnEdt(text, enter, permittedOnWriter, completed));
    }

    private boolean sendSensitiveTextOnEdt(char[] text, boolean enter, BooleanSupplier permittedOnWriter,
                                           Consumer<Boolean> completed) {
        if (text == null || text.length == 0) {
            return false;
        }
        byte[] bytes = encodeSensitiveText(text, enter);
        var attempt = captureInputTarget();
        try {
            boolean emitted = writeInput(bytes, false, RawCommunicationPacketKind.OUTGOING_SENSITIVE,
                    () -> attempt.getAsBoolean() && permittedOnWriter.getAsBoolean(), completed);
            if (emitted) {
                sensitiveAttempt = currentAttempt;
                evidenceTerminalSensitive = true;
                endRawCapture();
                Map<String, String> attributes = new LinkedHashMap<>();
                attributes.put("characters", Integer.toString(text.length));
                attributes.put("lines", Integer.toString(lineCount(text)));
                attributes.put("encodedBytes", Integer.toString(bytes.length));
                semanticModel.recordLocalActivity(SessionLocalActivityType.SENSITIVE_INPUT, "sensitive-input", attributes);
            }
            return emitted;
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    /**
     * Coordinates the encode sensitive text helper behavior for the surrounding workflow.
     */
    private byte[] encodeSensitiveText(char[] text, boolean enter) {
        ByteBuffer byteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(text));
        int textLength = byteBuffer.remaining();
        byte[] bytes = new byte[textLength + (enter ? 1 : 0)];
        try {
            byteBuffer.get(bytes, 0, textLength);
            if (enter) bytes[textLength] = '\r';
        } finally {
            if (byteBuffer.hasArray()) {
                Arrays.fill(byteBuffer.array(), (byte) 0);
            }
        }
        return bytes;
    }

    /**
     * Writes the write input data to the current target.
     */
    private boolean writeInput(byte[] bytes, boolean commandEditingCandidate, RawCommunicationPacketKind packetKind) {
        return writeInput(bytes, commandEditingCandidate, packetKind, () -> true);
    }

    private boolean writeInput(byte[] bytes, boolean commandEditingCandidate, RawCommunicationPacketKind packetKind,
                               BooleanSupplier permitted) {
        return writeInput(bytes, commandEditingCandidate, packetKind, permitted, ignored -> {});
    }

    private boolean writeInput(byte[] bytes, boolean commandEditingCandidate, RawCommunicationPacketKind packetKind,
                               BooleanSupplier permitted, Consumer<Boolean> completed) {
        return writeInputWithDisposition(bytes, commandEditingCandidate, packetKind, permitted, () -> {},
                disposition -> completed.accept(disposition == WriteDisposition.SENT));
    }

    private boolean writeInputWithDisposition(byte[] bytes, boolean commandEditingCandidate,
                                              RawCommunicationPacketKind packetKind, BooleanSupplier permitted,
                                              Runnable entering,
                                              Consumer<WriteDisposition> completed) {
        SessionConnectionAttempt attempt = currentAttempt;
        if (attempt == null || attempt.handle == null || attempt.terminalSignalled() || attempt.timeoutProtection.holding()) {
            return false;
        }
        if (!attempt.input.writeWithDisposition(attempt.handle, bytes, permitted, entering, completed)) {
            long now = monotonicNanos.getAsLong();
            if (!attempt.inputRejectionReported || now - attempt.inputRejectionReportedAt >= TimeUnit.SECONDS.toNanos(5)) {
                attempt.inputRejectionReported = true;
                attempt.inputRejectionReportedAt = now;
                String message = bytes.length > SessionInputWriter.MAX_PENDING_BYTES
                        ? "Terminal input exceeds the 1 MiB limit and was not queued."
                        : "Terminal input was not queued because the session is busy or closed.";
                reportDiagnostic(new UserDiagnostic("Terminal input", message));
            }
            return false;
        }
        if (captureAttempt == attempt && packetKind != RawCommunicationPacketKind.OUTGOING_SENSITIVE) {
            rawCommunicationCapture.captureOutgoing(packetKind, bytes);
        }
        semanticModel.recordBytesSent(bytes.length);
        if (commandEditingCandidate) {
            semanticModel.recordTerminalInput(bytes.length);
        }
        return true;
    }

    /**
     * Coordinates the line count helper behavior for the surrounding workflow.
     */
    private int lineCount(char[] text) {
        if (text == null || text.length == 0) {
            return 0;
        }
        int lines = 1;
        for (int index = 0; index < text.length; index++) {
            char character = text[index];
            if (character == '\r') {
                lines++;
                if (index + 1 < text.length && text[index + 1] == '\n') {
                    index++;
                }
            } else if (character == '\n') {
                lines++;
            }
        }
        return lines;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean sendMcpText(String text, BooleanSupplier permitted) {
        return withCurrentAttempt(() -> {
            if (!permitted.getAsBoolean()) {
                return false;
            }
            invalidateMcpCommand();
            return sendMcpTextOnEdt(text, permitted);
        });
    }

    @Override
    public boolean sendMcpPaste(String text, BooleanSupplier permitted) {
        return withCurrentAttempt(() -> terminalPanel.emitPasteText(text, permitted,
                bytes -> {
                    invalidateMcpCommand();
                    return writeInput(bytes, true, RawCommunicationPacketKind.OUTGOING_OTHER, permitted);
                }));
    }

    @Override
    public boolean submitMcpCommand(String text, String operationId, BooleanSupplier permitted,
                                    CommandReceipt receipt) {
        boolean queued = queueMcpCommand(text, operationId, permitted, receipt, ignored -> {});
        if (!queued) receipt.written(WriteDisposition.NOT_SENT);
        return queued;
    }

    private boolean sendMcpTextOnEdt(String text, BooleanSupplier permitted) {
        if (text == null || text.isEmpty()) {
            log.debug("MCP terminal text input rejected because text is empty");
            return false;
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        boolean emitted = writeInput(bytes, true, RawCommunicationPacketKind.OUTGOING_OTHER, permitted);
        if (emitted) {
            Map<String, String> attributes = new LinkedHashMap<>();
            attributes.put("characters", Integer.toString(text.length()));
            attributes.put("lines", Integer.toString(lineCount(text)));
            attributes.put("encodedBytes", Integer.toString(bytes.length));
            semanticModel.recordLocalActivity(SessionLocalActivityType.MCP_TERMINAL_INPUT, "mcp-text", attributes);
        }
        log.info("MCP terminal text input completed emitted={} characters={} bytes={}", emitted, text.length(), bytes.length);
        return emitted;
    }

    @Override
    public boolean sendMcpKeys(List<String> keyNames, BooleanSupplier permitted) {
        return withCurrentAttempt(() -> {
            if (!permitted.getAsBoolean()) {
                return false;
            }
            invalidateMcpCommand();
            return sendMcpKeysOnEdt(keyNames, permitted);
        });
    }

    private boolean sendMcpKeysOnEdt(List<String> keyNames, BooleanSupplier permitted) {
        if (keyNames == null || keyNames.isEmpty()) {
            log.debug("MCP terminal key input rejected because no keys were provided");
            return false;
        }
        byte[] bytes = encodeMcpKeys(keyNames);
        if (bytes.length == 0) {
            log.debug("MCP terminal key input rejected because no supported keys were provided keyCount={}", keyNames.size());
            return false;
        }
        boolean emitted = writeInput(bytes, true, RawCommunicationPacketKind.OUTGOING_OTHER, permitted);
        if (emitted) {
            Map<String, String> attributes = new LinkedHashMap<>();
            attributes.put("keys", Integer.toString(keyNames.size()));
            attributes.put("encodedBytes", Integer.toString(bytes.length));
            semanticModel.recordLocalActivity(SessionLocalActivityType.MCP_TERMINAL_INPUT, "mcp-keys", attributes);
        }
        log.info("MCP terminal key input completed emitted={} keyCount={} bytes={}",
                emitted,
                keyNames.size(),
                bytes.length);
        return emitted;
    }

    private byte[] encodeMcpKeys(List<String> keyNames) {
        StringBuilder builder = new StringBuilder();
        for (String keyName : keyNames) {
            builder.append(encodedMcpKey(keyName));
        }
        return builder.toString()
                      .getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Coordinates the encoded mcp key helper behavior for the surrounding workflow.
     */
    private String encodedMcpKey(String keyName) {
        String rawKeyName = keyName == null ? "" : keyName.trim();
        String normalized = rawKeyName.toUpperCase(java.util.Locale.ROOT);
        if (normalized.startsWith("CTRL+") && normalized.length() == 6) {
            char key = normalized.charAt(5);
            if (key >= '@' && key <= '_') {
                return Character.toString((char) (key & 0x1F));
            }
        }
        if (normalized.startsWith("ALT+") && rawKeyName.length() == 5) {
            return "\u001B" + rawKeyName.charAt(4);
        }
        if (rawKeyName.length() == 1) {
            return rawKeyName;
        }
        return switch (normalized) {
            case "ENTER", "RETURN" -> "\r";
            case "TAB" -> "\t";
            case "ESC", "ESCAPE" -> "\u001B";
            case "BACKSPACE" -> "\u007F";
            case "UP", "ARROWUP" -> "\u001B[A";
            case "DOWN", "ARROWDOWN" -> "\u001B[B";
            case "RIGHT", "ARROWRIGHT" -> "\u001B[C";
            case "LEFT", "ARROWLEFT" -> "\u001B[D";
            case "HOME" -> "\u001B[H";
            case "END" -> "\u001B[F";
            case "PAGEUP", "PGUP" -> "\u001B[5~";
            case "PAGEDOWN", "PGDN" -> "\u001B[6~";
            case "DELETE", "DEL" -> "\u001B[3~";
            case "INSERT", "INS" -> "\u001B[2~";
            default -> "";
        };
    }

    private boolean writeUserInput(TerminalInputSource source, byte[] bytes) {
        return withCurrentAttempt(() -> {
            if (holdActive()) return false;
            if (source != TerminalInputSource.TERMINAL_REPLY) {
                invalidateMcpCommand();
            }
            boolean accepted = writeInput(bytes, source != TerminalInputSource.TERMINAL_REPLY, packetKind(source));
            if (accepted && source == TerminalInputSource.KEYBOARD) {
                acknowledgeShellTimeout();
                attentionWatch.keyboardInput();
            }
            return accepted;
        });
    }

    private void invalidateMcpCommand() {
        stagedPromptRevision++;
        pendingMcpCommand = null;
        runningMcpCommand = null;
    }

    private RawCommunicationPacketKind packetKind(TerminalInputSource source) {
        return switch (source) {
            case KEYBOARD -> RawCommunicationPacketKind.OUTGOING_KEYBOARD;
            case MOUSE -> RawCommunicationPacketKind.OUTGOING_MOUSE;
            case OTHER, TERMINAL_REPLY -> RawCommunicationPacketKind.OUTGOING_OTHER;
        };
    }

    /**
     * Handles the handle event event for the current state.
     */
    private void handleEvent(SessionConnectionAttempt attempt, SshShellSessionEvent event) {
        switch (event.type()) {
            case OUTPUT -> attempt.output.accept(event.byteCount(), event::copyRange, attempt.isConnectingThread());
            case CLOSED -> attempt.finish(() -> finishAttempt(attempt, null), false);
            case FAILURE -> attempt.finish(() -> finishAttempt(attempt, diagnosticMapper.interruptedSession()), false);
            case CONNECTION_STEP -> SwingUtilities.invokeLater(() -> recordConnectionStep(attempt, event));
            case STATE -> { /* Handle publication and queue completion own public state. */ }
        }
    }

    private void finishAttempt(SessionConnectionAttempt attempt, UserDiagnostic failure) {
        if (attempt != currentAttempt) {
            return;
        }
        publishWatch(cz.auderis.audatty.mcp.api.McpWatch.Kind.DISCONNECTED, "SSH_CHANNEL", "HIGH", false);
        watchedCommandId = null;
        retireTimeoutProtection(attempt);
        currentAttempt = null;
        attempt.timeoutProtection.forgetTmux();
        endRawCapture();
        sensitiveAttempt = null;
        attempt.handle = null;
        stopAntiIdle();
        attempt.stop();
        if (failure == null) {
            reportStatus(SshConnectionState.DISCONNECTED, "REMOTE CLOSED");
        } else {
            publishFailure(failure, attempt.automaticResume);
        }
    }

    private void recordConnectionStep(SessionConnectionAttempt attempt, SshShellSessionEvent event) {
        if (attempt != currentAttempt) {
            return;
        }
        semanticModel.recordConnectionStep(
                event.attributes().getOrDefault("step", event.message()),
                event.attributes().getOrDefault("status", ""),
                "ssh-session",
                event.attributes().getOrDefault("detail", ""));
        recordForwardingFailure(attempt, event);
    }

    private void applyOutput(SessionConnectionAttempt attempt, byte[] bytes) {
        if (attempt != currentAttempt) {
            return;
        }
        semanticModel.recordBytesReceived(bytes.length);
        var screen = terminalPanel.screen();
        long contentBefore = screen.contentRevision();
        long linesBefore = screen.logicalOutputLines();
        final boolean outputDisplayed = terminalPanel.acceptOutput(bytes);
        attentionWatch.output(bytes.length > 0, screen.contentRevision() != contentBefore,
                screen.logicalOutputLines() != linesBefore);
        if (attempt == currentAttempt && attempt == captureAttempt) {
            rawCommunicationCapture.captureIncoming(bytes, outputDisplayed);
        }
    }

    public SessionAttentionWatch attentionWatch() {
        return attentionWatch;
    }

    public void onAttentionAlert(Consumer<SessionAttentionWatch.Alert> consumer) {
        attentionAlert = consumer;
    }

    private void publishOutputState(SessionConnectionAttempt attempt) {
        boolean alternateScreen = terminalPanel.alternateScreen();
        if (attempt == currentAttempt && alternateScreen != lastAlternateScreen) {
            lastAlternateScreen = alternateScreen;
            if (alternateScreen) attempt.timeoutProtection.alternateScreenEntered();
            stagedPromptRevision++;
            if (alternateScreen) publishWatch(cz.auderis.audatty.mcp.api.McpWatch.Kind.OPERATOR_ATTENTION,
                    "ALTERNATE_SCREEN", "LOW", false);
            semanticModel.recordAlternateScreen(alternateScreen);
            statusConsumer.accept(new TerminalSessionStatus(currentState, currentState.name(), alternateScreen));
        }
    }

    /**
     * Tracks a failed forwarding rule and shows a warning when its startup policy requests one.
     */
    private void recordForwardingFailure(SessionConnectionAttempt attempt, SshShellSessionEvent event) {
        final Map<String, String> attributes = event.attributes();
        if (!SshShellSessionEvent.PORT_FORWARDING_STEP.equals(attributes.get("step"))
                || !"FAILED".equals(attributes.get("status"))) {
            return;
        }
        final String rule = attributes.getOrDefault("rule", "");
        failedForwardingRules.add(rule);
        if ("false".equals(attributes.get("showWarning"))) return;
        SwingUtilities.invokeLater(() -> {
            if (attempt == currentAttempt) {
                if (!attempt.automaticResume) {
                    reportDiagnostic(new UserDiagnostic(
                            "Port Forwarding Failure",
                            "Forwarding rule '" + rule + "' could not start. " + attributes.getOrDefault("guidance", "")));
                }
            }
        });
    }

    /**
     * Coordinates the start anti idle helper behavior for the surrounding workflow.
     */
    private void startAntiIdle(SessionConnectionAttempt attempt, SshAntiIdlePolicy policy) {
        if (!policy.canEmit()) {
            log.debug("SSH shell anti-idle disabled for current session");
            return;
        }
        long intervalSeconds = policy.interval().toSeconds();
        byte[] bytes = policy.encodedSequence();
        log.info("SSH shell anti-idle started intervalSeconds={} bytes={}", intervalSeconds, bytes.length);
        antiIdleTask = antiIdleExecutor.scheduleAtFixedRate(
                () -> SwingUtilities.invokeLater(() -> {
                    if (attempt == currentAttempt && !attempt.timeoutProtection.holding() && attempt.handle != null
                            && attempt.input.write(attempt.handle, bytes)) {
                        if (attempt == captureAttempt) {
                            rawCommunicationCapture.captureOutgoing(RawCommunicationPacketKind.OUTGOING_OTHER, bytes);
                        }
                    }
                }),
                intervalSeconds,
                intervalSeconds,
                TimeUnit.SECONDS);
    }

    /**
     * Coordinates the paste activity attributes helper behavior for the surrounding workflow.
     */
    private Map<String, String> pasteActivityAttributes(cz.auderis.audatty.terminal.swing.TerminalPasteActivity activity) {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("outcome", activity.outcome()
                                          .name());
        attributes.put("action", activity.selectedAction()
                                         .map(Enum::name)
                                         .orElse(""));
        attributes.put("reason", activity.reason());
        attributes.put("originalCharacters", Integer.toString(activity.originalCharacterCount()));
        attributes.put("emittedCharacters", Integer.toString(activity.emittedCharacterCount()));
        attributes.put("originalLines", Integer.toString(activity.originalLineCount()));
        attributes.put("emittedLines", Integer.toString(activity.emittedLineCount()));
        attributes.put("bracketedPaste", Boolean.toString(activity.bracketedPaste()));
        attributes.put("findings", String.join(",", activity.findingCodes()));
        return attributes;
    }

    /**
     * Records the record port forwarding activity observation for diagnostics and semantic state.
     */
    private void recordPortForwardingActivity(ForwardingSummary forwarding) {
        if (forwarding.enabled() == 0) {
            return;
        }
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("enabledRules", Long.toString(forwarding.enabled()));
        attributes.put("localRules", Long.toString(forwarding.local()));
        attributes.put("remoteRules", Long.toString(forwarding.remote()));
        attributes.put("dynamicRules", Long.toString(forwarding.dynamic()));
        attributes.put("failedRules", Integer.toString(failedForwardingRules.size()));
        semanticModel.recordLocalActivity(SessionLocalActivityType.PORT_FORWARDING, "ssh-session", attributes);
    }

    private void recordPolicyDecision(
            TerminalFeaturePolicyDecision decision,
            TerminalSemanticEvent event,
            SessionPolicyContext context
    ) {
        SessionPolicyContext policyContext = context == null ? SessionPolicyContext.unknown() : context;
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("feature", decision.feature());
        attributes.put("outcome", decision.outcome()
                                          .name());
        attributes.put("reason", decision.reason());
        attributes.put("sessionId", policyContext.sessionId()
                                                 .orElse(""));
        attributes.put("savedServerId", policyContext.savedServerId()
                                                     .orElse(""));
        attributes.put("connectionState", policyContext.connectionState()
                                                       .orElse(""));
        attributes.put("shellState", policyContext.shellState()
                                                  .name());
        attributes.put("currentDirectoryHostMismatch", Boolean.toString(policyContext.currentDirectoryHostMismatch()));
        attributes.put("eventType", event.type()
                                         .name());
        if (event.type() == TerminalSemanticEventType.CLIPBOARD_REQUEST) {
            attributes.put("selection", event.attributes()
                                             .getOrDefault("selection", ""));
            attributes.put("encodedBytes", event.attributes()
                                                .getOrDefault("encodedBytes", "0"));
        } else if (event.type() == TerminalSemanticEventType.HYPERLINK) {
            attributes.put("active", event.attributes()
                                          .getOrDefault("active", "false"));
        }
        semanticModel.recordLocalActivity(SessionLocalActivityType.POLICY_DECISION, "terminal-policy", attributes);
    }

    private record ForwardingSummary(long local, long remote, long dynamic) {
        private static ForwardingSummary from(List<SshPortForwardingRule> rules) {
            return new ForwardingSummary(count(rules, SshPortForwardingKind.LOCAL),
                    count(rules, SshPortForwardingKind.REMOTE), count(rules, SshPortForwardingKind.DYNAMIC));
        }

        private static long count(List<SshPortForwardingRule> rules, SshPortForwardingKind kind) {
            return rules.stream().filter(rule -> rule.enabled() && rule.kind() == kind).count();
        }

        private long enabled() {
            return local + remote + dynamic;
        }
    }

    /**
     * Parses the parse integer value from user or protocol input.
     */
    private int parseInteger(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            log.trace("Ignoring non-numeric terminal event attribute value={}", value, exception);
            return 0;
        }
    }

    /**
     * Returns parameters that can be reused for reconnect without prompting.
     * Password sessions are not reconnectable because the password is not
     * retained; public-key sessions keep their anti-idle, keepalive, and
     * port-forwarding settings.
     */
    static SshConnectionParameters reconnectableParameters(SshConnectionParameters parameters) {
        if (parameters == null || parameters.reviewedRoute() != null) {
            return null;
        }
        return switch (parameters.authentication()) {
            case SshAuthentication.Password ignored -> null;
            case SshAuthentication.KeyboardInteractive ignored -> null;
            case SshAuthentication.AgentIdentity ignored -> null;
            case SshAuthentication.PublicKeyFile publicKey -> new SshConnectionParameters(
                    parameters.host(),
                    parameters.port(),
                    parameters.username(),
                    new SshAuthentication.PublicKeyFile(publicKey.privateKeyFile(), null, publicKey.certificateFile()),
                    parameters.antiIdlePolicy(),
                    parameters.keepalivePolicy(),
                    parameters.portForwardingRules());
        };
    }
}
