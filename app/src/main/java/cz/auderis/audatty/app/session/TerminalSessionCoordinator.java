package cz.auderis.audatty.app.session;

import com.google.inject.Inject;
import cz.auderis.audatty.app.diagnostics.RawCommunicationCaptureBuffer;
import cz.auderis.audatty.app.diagnostics.RawCommunicationPacketKind;
import cz.auderis.audatty.app.diagnostics.UserDiagnostic;
import cz.auderis.audatty.app.diagnostics.UserDiagnosticMapper;
import cz.auderis.audatty.app.policy.DefaultTerminalFeaturePolicyService;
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
import cz.auderis.audatty.ssh.SshProtocolDetails;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.audatty.terminal.swing.TerminalHyperlinkActivation;
import cz.auderis.audatty.terminal.swing.TerminalInputListener;
import cz.auderis.audatty.terminal.swing.TerminalInputSource;
import lombok.extern.slf4j.Slf4j;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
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
    private final SessionCommandTracking commands;
    private final SessionInputDispatch inputDispatch;
    private final SessionSudoController sudoController;
    private final SessionSemanticEvents semanticEvents;
    private final SessionTimeoutController timeoutController;
    private final TmuxTimeoutControl tmuxTimeout;
    private final long timeoutClockOrigin;
    private final TerminalFeaturePolicyService terminalFeaturePolicyService;
    private final SessionCommunicationCapture communication = new SessionCommunicationCapture();
    private final LongSupplier monotonicNanos;
    private final SessionHealth health;
    private final SessionAttentionWatch attentionWatch;
    private Consumer<SessionAttentionWatch.Alert> attentionAlert = _ -> {};
    private final Set<SessionConnectionAttempt> attempts = new HashSet<>();
    private final CompletableFuture<Void> disposal = new CompletableFuture<>();
    private final SessionForwardingActivity forwardingActivity;
    private Exception cleanupFailure;
    private volatile long connectionAttemptsStarted;
    private volatile long stagedPromptRevision;
    private volatile boolean evidenceTerminalSensitive;
    private volatile long captureOpenedFor;
    private volatile boolean closed;
    private volatile ExecutionContext.Environment environment = ExecutionContext.Environment.UNSPECIFIED;
    private volatile SessionConnectionAttempt currentAttempt;
    private volatile SshConnectionParameters reconnectParameters;
    private volatile boolean retryable;
    private volatile ScheduledFuture<?> antiIdleTask;
    private volatile Consumer<TerminalSessionStatus> statusConsumer = ignored -> {
    };
    private volatile Consumer<UserDiagnostic> diagnosticConsumer = ignored -> {
    };
    public record SudoEvent(java.util.UUID requestId, cz.auderis.audatty.terminal.core.SudoAskpassSignal signal) {}
    private final SessionClipboardRequests clipboardRequests;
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
        this.health = new SessionHealth(monotonicNanos, log);
        this.commands = new SessionCommandTracking(monotonicNanos, this::timeoutSessionId);
        this.attentionWatch = new SessionAttentionWatch(monotonicNanos, alert -> attentionAlert.accept(alert));
        this.timeoutClockOrigin = monotonicNanos.getAsLong();
        this.diagnosticMapper = new UserDiagnosticMapper();
        this.semanticModel = new DefaultSessionSemanticModel();
        this.clipboardRequests = new SessionClipboardRequests(semanticModel, () -> currentAttempt, log);
        this.forwardingActivity = new SessionForwardingActivity(semanticModel, () -> currentAttempt, this::reportDiagnostic);
        this.timeoutController = new SessionTimeoutController(terminalPanel, clipboardRequests, commands,
                () -> currentAttempt, () -> currentState == SshConnectionState.CONNECTED, () -> closed);
        this.inputDispatch = new SessionInputDispatch(terminalPanel, semanticModel, commands, communication,
                monotonicNanos, attentionWatch, () -> currentAttempt, this::captureInputTarget, this::withCurrentAttempt,
                timeoutController::holdActive, timeoutController::acknowledgeShellTimeout, () -> stagedPromptRevision++, () -> {
                    evidenceTerminalSensitive = true;
                    endRawCapture();
                }, this::reportDiagnostic);
        this.sudoController = new SessionSudoController(() -> currentAttempt, communication,
                () -> evidenceTerminalSensitive = true, this::reportDiagnostic);
        terminalPanel.observeSudoAskpass(sudoController::onSignal);
        this.terminalFeaturePolicyService = terminalFeaturePolicyService == null
                ? new DefaultTerminalFeaturePolicyService()
                : terminalFeaturePolicyService;
        this.semanticEvents = new SessionSemanticEvents(terminalPanel, semanticModel, commands, clipboardRequests,
                this.terminalFeaturePolicyService, attentionWatch, () -> currentState == SshConnectionState.CONNECTED,
                timeoutController::currentProtection, () -> stagedPromptRevision++);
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
                inputDispatch.writeUserInput(TerminalInputSource.OTHER, bytes);
            }

            /**
             * {@inheritDoc}
             */
            @Override
            public void onInput(TerminalInputSource source, byte[] bytes) {
                inputDispatch.writeUserInput(source, bytes);
            }

            @Override
            public boolean acceptInput(TerminalInputSource source, byte[] bytes) {
                return inputDispatch.writeUserInput(source, bytes);
            }
        });
        terminalPanel.addSemanticEventListener(semanticEvents::handleTerminalSemanticEvent);
        terminalPanel.addFocusStateListener(semanticModel::recordTerminalFocus);
        terminalPanel.addPasteActivityListener(activity -> semanticModel.recordLocalActivity(
                SessionLocalActivityType.PASTE,
                "terminal-panel",
                semanticEvents.pasteActivityAttributes(activity)));
        terminalPanel.addSizeListener(size -> onEdt(() -> {
            semanticModel.recordTerminalSize(size);
            SessionConnectionAttempt attempt = currentAttempt;
            if (attempt != null && attempt.handle != null) {
                attempt.input.resize(attempt.handle, size);
            }
        }));
    }

    public void setWatchEvents(Consumer<cz.auderis.audatty.mcp.api.McpWatch.Event> listener) {
        commands.setWatchEvents(listener);
    }

    public String watchedCommandId() {
        return commands.watchedCommandId();
    }

    /**
     * Reports a failed queued write unless the session was already replaced or
     * closed.
     */
    private void handleWriteFailure(SessionConnectionAttempt attempt, IOException exception) {
        attempt.finish(() -> finishAttempt(attempt, diagnosticMapper.map(exception), SessionHealth.End.WRITE_FAILED), true);
    }

    public void setShellTimeoutSettings(ShellTimeoutSettings policy) { timeoutController.setShellTimeoutSettings(policy); }
    public ShellTimeoutSettings shellTimeoutSettings() { return timeoutController.shellTimeoutSettings(); }
    public ShellTimeout.Warning shellTimeoutWarning() { return timeoutController.shellTimeoutWarning(); }
    public boolean shellHeld() { return timeoutController.shellHeld(); }
    public void runAutomaticShellHold(boolean displaySleep) { timeoutController.runAutomaticShellHold(displaySleep); }
    public boolean canHoldShell() { return timeoutController.canHoldShell(); }
    public void holdShell() { timeoutController.holdShell(); }
    public String shellTimeoutDiagnostic() { return timeoutController.shellTimeoutDiagnostic(); }
    public long armedTmuxPanes() { return timeoutController.armedTmuxPanes(); }

    public Optional<SshProtocolDetails> sshProtocolDetails() {
        var attempt = currentAttempt;
        if (attempt == null || attempt.terminalSignalled() || currentState != SshConnectionState.CONNECTED) {
            return Optional.empty();
        }
        var handle = attempt.handle;
        return handle == null ? Optional.empty() : handle.protocolDetails();
    }

    private String timeoutSessionId() {
        return semanticModel.snapshot().identity().map(SessionIdentity::sessionId).orElse("");
    }

    public List<CommandRanges.Block> commandRanges() {
        return commands.ranges();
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
        long expected = commands.evidenceEpoch();
        return () -> !closed && expected == commands.evidenceEpoch();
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
            commands.restartCapture();
            captureOpenedFor = connectionAttemptsStarted;
            return true;
        });
    }

    java.util.Optional<CommandRanges.Block> commandOutputAnchor(String operationId) {
        return commands.commandOutputAnchor(operationId);
    }

    public boolean hasEvidenceAnchor(String operationId) {
        return withCurrentAttempt(() -> commands.hasEvidenceAnchor(operationId));
    }

    public boolean commandOutputRangeUnavailable(String operationId) {
        return withCurrentAttempt(() -> commands.commandOutputRangeUnavailable(operationId, terminalPanel.screen()));
    }

    public java.util.Optional<String> evidenceOperationId(CommandRanges.Block block) {
        return commands.evidenceOperationId(block);
    }

    public void setStatusConsumer(Consumer<TerminalSessionStatus> statusConsumer) {
        this.statusConsumer = statusConsumer == null ? ignored -> {
        } : statusConsumer;
    }

    public void setDiagnosticConsumer(Consumer<UserDiagnostic> diagnosticConsumer) {
        this.diagnosticConsumer = diagnosticConsumer == null ? ignored -> {
        } : diagnosticConsumer;
    }

    public void setSudoRequestHandler(Consumer<SudoEvent> handler) { sudoController.handler(handler); }

    public void sudoDialogEnded(String token, java.util.UUID requestId) { sudoController.dialogEnded(token, requestId); }

    public boolean isSudoRequestCurrent(String token, java.util.UUID requestId) { return sudoController.isCurrent(token, requestId); }

    public void cancelSudoRequest(String token, java.util.UUID requestId) { sudoController.cancel(token, requestId); }

    public boolean sendSudoResponse(String token, java.util.UUID requestId, char[] value) {
        return sudoController.send(token, requestId, value);
    }
    public void setClipboardRequestHandler(TerminalClipboardRequestHandler handler) {
        clipboardRequests.setHandler(handler);
    }

    public SessionSemanticStateSource semanticStateSource() {
        return semanticModel;
    }

    /**
     * Returns the live raw communication capture owned by this session.
     */
    public RawCommunicationCaptureBuffer rawCommunicationCapture() {
        return communication.buffer();
    }

    public boolean beginRawCapture() {
        return communication.begin(currentAttempt, () -> captureInputTarget().getAsBoolean());
    }

    public void endRawCapture() {
        communication.end();
    }

    /** Pin the report listener and admit only operator input while the prepared selection is in use. */
    public Runnable observeSnippetInstallation(BooleanSupplier current,
            Consumer<cz.auderis.audatty.terminal.core.SnippetInstallSignal> listener, Consumer<Boolean> ready) {
        var attempt = currentAttempt;
        if (attempt == null || !current.getAsBoolean() || attempt.timeoutProtection.holding()
                || commands.hasUnsettledCommand() || clipboardRequests.approvalPending()) return null;
        var release = attempt.input.restrictToOperator();
        if (release == null) return null;
        communication.end();
        communication.markSensitive(attempt);
        evidenceTerminalSensitive = true;
        var remove = terminalPanel.observeSnippetInstallation(signal -> {
            if (current.getAsBoolean() && attempt == currentAttempt) listener.accept(signal);
        });
        var observing = new java.util.concurrent.atomic.AtomicBoolean(true);
        attempt.timeoutProtection.suspendForInstallation(ok -> SwingUtilities.invokeLater(() -> {
            if (observing.get()) ready.accept(ok && current.getAsBoolean());
        }));
        return () -> { observing.set(false); remove.run(); release.run(); };
    }

    public boolean isRawCaptureActive() {
        return communication.active();
    }

    public java.util.Optional<SnippetInstallSession> beginSnippetInstallation(BooleanSupplier current,
            Consumer<cz.auderis.audatty.terminal.core.SnippetInstallSignal> listener, Runnable changed) {
        var attempt = currentAttempt;
        if (attempt == null || !current.getAsBoolean() || attempt.timeoutProtection.holding()
                || commands.hasUnsettledCommand() || clipboardRequests.approvalPending() || attempt.snippetInstallation != null)
            return java.util.Optional.empty();
        var lease = attempt.input.beginSnippetLease();
        if (lease == null) return java.util.Optional.empty();
        communication.end(); communication.markSensitive(attempt); evidenceTerminalSensitive = true;
        terminalPanel.setLocalInputBlocked(true);
        var controller = new SessionSnippetController(attempt, lease, terminalPanel,
                () -> current.getAsBoolean() && attempt == currentAttempt, terminalPanel::alternateScreen,
                () -> semanticModel.snapshot().shellState(), () -> stagedPromptRevision,
                () -> { if (attempt == currentAttempt || currentAttempt == null) terminalPanel.setLocalInputBlocked(false); attempt.snippetInstallation = null; }, changed);
        attempt.snippetInstallation = controller;
        controller.listener(terminalPanel.observeSnippetInstallation(signal -> { if (controller.isCurrent()) listener.accept(signal); }));
        attempt.timeoutProtection.suspendForInstallation(ok -> onEdt(() -> controller.ready(ok)));
        changed.run();
        return java.util.Optional.of(controller);
    }

    public boolean snippetInstallationActive() {
        var attempt = currentAttempt;
        return attempt != null && attempt.snippetInstallation != null && attempt.snippetInstallation.isCurrent();
    }

    public static int maximumInputBytes() { return SessionInputWriter.MAX_PENDING_BYTES; }

    int outputHighWaterBytes() {
        return currentAttempt == null ? 0 : currentAttempt.output.highWaterBytes();
    }

    public void recordIdentity(SessionIdentity identity) {
        semanticModel.recordIdentity(identity);
    }

    public void recordSessionStarted(boolean selected) {
        semanticModel.recordSessionStarted(selected);
    }

    public void recordSelected(boolean selected) {
        semanticModel.recordSelected(selected);
    }

    public void recordParserPlugin(String parserPluginId) {
        semanticModel.recordParserPlugin(parserPluginId);
    }

    public void recordTerminalIdentity(String term, List<String> environmentVariableNames) {
        semanticModel.recordTerminalIdentity(term, environmentVariableNames);
    }

    public void recordFeaturePolicy(SessionFeaturePolicyState featurePolicy) {
        semanticModel.recordFeaturePolicy(featurePolicy);
    }

    public void recordSpecialKeyMode(boolean specialKeysSentToServer) {
        semanticModel.recordSpecialKeyMode(specialKeysSentToServer);
    }

    public void recordHeuristicObservations(List<SemanticObservation> observations) {
        semanticModel.recordHeuristicObservations(observations);
    }

    public void connect(SshConnectionParameters parameters) {
        onEdt(() -> startAttempt(parameters, false));
    }

    private void startAttempt(SshConnectionParameters parameters, boolean automaticResume) {
        if (!canConnect()) {
            return;
        }
        if (connectionAttemptsStarted > 0) {
            terminalPanel.resetConnectionState();
            commands.resetRanges();
            semanticModel.resetShellObservations();
            commands.clearAttemptEvidence();
        }
        communication.reset();
        evidenceTerminalSensitive = false;
        commands.advanceEvidenceEpoch();
        connectionAttemptsStarted++;
        retryable = false;
        SessionConnectionAttempt attempt = new SessionConnectionAttempt(
                this::applyOutput, this::publishOutputState, this::handleWriteFailure, automaticResume);
        timeoutController.clearRetiredDiagnostic();
        attempt.timeoutProtection = new ShellTimeoutProtection(attempt, tmuxTimeout, new ShellTimeoutProtection.Desktop() {
            @Override public ShellTimeoutSettings settings() { return timeoutController.shellTimeoutSettings(); }
            @Override public boolean current(SessionConnectionAttempt candidate) { return currentAttempt == candidate; }
            @Override public boolean alternateScreen() { return terminalPanel.alternateScreen(); }
            @Override public long nanoTime() { return monotonicNanos.getAsLong(); }
            @Override public long clockOrigin() { return timeoutClockOrigin; }
            @Override public String sessionId() { return timeoutSessionId(); }
            @Override public void inputBlocked(ShellTimeoutProtection owner, boolean blocked) { timeoutController.setTimeoutInputBlocked(owner, blocked); }
        });
        currentAttempt = attempt;
        health.begin(connectionAttemptsStarted, automaticResume, parameters.keepalivePolicy().effectiveShellInterval().toSeconds(),
                attempt.traffic);
        attentionWatch.reset();
        attempts.add(attempt);
        attempt.disposed.whenComplete((_, failure) -> SwingUtilities.invokeLater(() -> onDisposed(attempt, failure)));
        // Only the connector worker receives credentials. Its EDT handoff captures
        // key-only reconnect data and policy metadata.
        SshConnectionParameters reusable = reconnectableParameters(parameters);
        SessionForwardingActivity.ForwardingSummary forwarding = SessionForwardingActivity.ForwardingSummary.from(parameters.portForwardingRules());
        SshAntiIdlePolicy antiIdle = parameters.antiIdlePolicy();
        TerminalSize initialSize = terminalPanel.prepareInitialTerminalSize();
        semanticModel.recordTerminalSize(initialSize);
        semanticModel.setRemoteHost(parameters.host());
        forwardingActivity.reset();
        reportStatus(SshConnectionState.CONNECTING, automaticResume ? "Reconnecting after system sleep…" : "CONNECTING");
        boolean directRoute = parameters.reviewedRoute() == null;
        attempt.start(connector, parameters, initialSize, event -> handleEvent(attempt, event),
                session -> installHandle(attempt, session, initialSize, reusable, forwarding, antiIdle),
                failure -> connectFailed(attempt, failure, directRoute));
    }

    private void installHandle(SessionConnectionAttempt attempt, SshShellSession session, TerminalSize initialSize,
                               SshConnectionParameters reusable, SessionForwardingActivity.ForwardingSummary forwarding, SshAntiIdlePolicy antiIdle) {
        if (attempt != currentAttempt) {
            return;
        }
        attempt.handle = session;
        attempt.verifiedBinding = session.connectionBinding();
        reconnectParameters = reusable;
        if (attempt.output.open() && attempt.publishIfLive()) {
            health.connected();
            TerminalSize currentSize = terminalPanel.currentTerminalSize();
            if (!initialSize.equals(currentSize)) {
                attempt.input.resize(session, currentSize);
            }
            forwardingActivity.recordPortForwardingActivity(forwarding);
            startAntiIdle(attempt, antiIdle);
            if (!attempt.terminalSignalled()) {
                reportStatus(SshConnectionState.CONNECTED, "CONNECTED");
            }
        }
    }

    private void connectFailed(SessionConnectionAttempt attempt, Exception failure, boolean directRoute) {
        if (attempt != currentAttempt) {
            return;
        }
        attempt.finish(() -> {
            if (attempt == currentAttempt) retryable = directRoute;
            finishAttempt(attempt, diagnosticMapper.map(failure), SessionHealth.End.CONNECT_FAILED);
        }, true);
        attempt.output.open();
    }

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

    public boolean canReconnect() {
        return !closed && reconnectParameters != null
                && currentState != SshConnectionState.CONNECTING
                && currentState != SshConnectionState.DISCONNECTING;
    }

    /**
     * Returns whether the last attempt failed to connect and the user may try again from the profile.
     * Credentials are not kept, so a retry resolves the connection parameters again.
     * A reviewed SSH route needs a new review and is excluded.
     */
    public boolean canRetry() {
        return retryable && canConnect();
    }

    public boolean canReconnectOrRetry() {
        return canReconnect() || canRetry();
    }

    public boolean canConnect() {
        return !closed && currentState != SshConnectionState.CONNECTING
                && currentState != SshConnectionState.DISCONNECTING
                && currentState != SshConnectionState.CONNECTED;
    }

    public boolean canDisconnect() {
        return !closed && currentState == SshConnectionState.CONNECTED;
    }

    public boolean hasPendingCleanup() {
        return !attempts.isEmpty();
    }

    public boolean replayInputSequence(String text) {
        return replayInputSequence(text, false, () -> true);
    }

    public boolean replayInputSequence(String text, boolean enter, BooleanSupplier current) {
        return withCurrentAttempt(() -> inputDispatch.replayInputSequenceOnEdt(text, enter, current));
    }

    public boolean submitEditorText(String text, boolean enter) {
        BooleanSupplier current = captureInputTarget();
        return withCurrentAttempt(() -> current.getAsBoolean() && terminalPanel.sendEditorText(text, enter));
    }

    public boolean submitSnippetText(String text, boolean enter, BooleanSupplier current) {
        return withCurrentAttempt(() -> inputDispatch.submitSnippetTextOnEdt(text, enter, current));
    }

    public void recordSftpTransferActivity(SftpTransferActivity activity) {
        semanticEvents.recordSftpTransferActivity(activity);
    }

    public void recordHyperlinkActivation(String outcome, String reason, TerminalHyperlinkActivation activation) {
        semanticEvents.recordHyperlinkActivation(outcome, reason, activation);
    }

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
        sudoController.retire(attempt);
        timeoutController.retireTimeoutProtection(attempt, false);
        health.end(forSleep ? SessionHealth.End.SYSTEM_SLEEP : SessionHealth.End.LOCAL_DISCONNECT);
        currentAttempt = null;
        communication.reset();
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
            timeoutController.cancelTmuxProtection(attempt, () -> {
                if (currentAttempt == null && connectionAttemptsStarted == retiredGeneration) {
                    timeoutController.rememberRetiredDiagnostic(attempt);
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
            communication.reset();
            var lastAttempt = currentAttempt;
            health.end(SessionHealth.End.SESSION_CLOSED);
            if (lastAttempt != null) sudoController.retire(lastAttempt);
            if (lastAttempt != null) lastAttempt.timeoutProtection.shutdown();
            currentAttempt = null;
            reconnectParameters = null;
            stopAntiIdle();
            antiIdleExecutor.shutdownNow();
            attempts.stream().filter(attempt -> attempt != lastAttempt && !attempt.timeoutProtection.cancelling())
                    .forEach(SessionConnectionAttempt::stop);
            timeoutController.cancelTmuxProtection(lastAttempt, () -> {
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

    private void stopAntiIdle() {
        ScheduledFuture<?> task = antiIdleTask;
        if (task == null) {
            return;
        }
        task.cancel(false);
        antiIdleTask = null;
        log.info("SSH shell anti-idle stopped");
    }

    private void reportStatus(SshConnectionState state, String message) {
        semanticModel.recordConnectionState(state.name());
        lastAlternateScreen = terminalPanel.alternateScreen();
        semanticModel.recordAlternateScreen(lastAlternateScreen);
        currentState = state;
        statusConsumer.accept(new TerminalSessionStatus(state, message, lastAlternateScreen));
    }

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
        commands.setCompletedCommandLookup(lookup);
    }

    public CompletableFuture<Boolean> submitStagedCommand(String text, String operationId, BooleanSupplier permitted,
                                                   CommandReceipt receipt) {
        var written = new CompletableFuture<Boolean>();
        if (!inputDispatch.queueMcpCommand(text, operationId, permitted, receipt, written::complete)) {
            receipt.written(WriteDisposition.NOT_SENT);
            written.complete(false);
        }
        return written;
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
                && inputDispatch.sendSensitiveTextOnEdt(text, enter, permittedOnWriter, completed));
    }

    @Override
    public boolean sendMcpText(String text, BooleanSupplier permitted) {
        return inputDispatch.sendMcpText(text, permitted);
    }

    @Override
    public boolean sendMcpPaste(String text, BooleanSupplier permitted) {
        return inputDispatch.sendMcpPaste(text, permitted);
    }

    @Override
    public boolean sendMcpKeys(List<String> keys, BooleanSupplier permitted) {
        return inputDispatch.sendMcpKeys(keys, permitted);
    }

    @Override
    public boolean submitMcpCommand(String text, String operationId, BooleanSupplier permitted, CommandReceipt receipt) {
        return inputDispatch.submitMcpCommand(text, operationId, permitted, receipt);
    }

    private void handleEvent(SessionConnectionAttempt attempt, SshShellSessionEvent event) {
        switch (event.type()) {
            case OUTPUT -> {
                attempt.traffic.read(event.byteCount());
                attempt.output.accept(event.byteCount(), event::copyRange, attempt.isConnectingThread());
            }
            case CLOSED -> attempt.finish(() -> finishAttempt(attempt, null, switch (event.closeReason()) {
                case REMOTE_DISCONNECT -> SessionHealth.End.REMOTE_DISCONNECT;
                case IDLE_TIMEOUT -> SessionHealth.End.IDLE_TIMEOUT;
                case TRANSPORT_ERROR -> SessionHealth.End.TRANSPORT_ERROR;
                case UNKNOWN -> SessionHealth.End.UNKNOWN;
            }), false);
            case FAILURE -> attempt.finish(() -> finishAttempt(attempt, diagnosticMapper.interruptedSession(),
                    SessionHealth.End.TRANSPORT_ERROR), false);
            case CONNECTION_STEP -> SwingUtilities.invokeLater(() -> recordConnectionStep(attempt, event));
            case STATE -> { /* Handle publication and queue completion own public state. */ }
        }
    }

    private void finishAttempt(SessionConnectionAttempt attempt, UserDiagnostic failure, SessionHealth.End reason) {
        if (attempt != currentAttempt) {
            return;
        }
        health.end(reason);
        commands.disconnected();
        timeoutController.retireTimeoutProtection(attempt, true);
        sudoController.retire(attempt);
        currentAttempt = null;
        attempt.timeoutProtection.forgetTmux();
        communication.reset();
        attempt.handle = null;
        stopAntiIdle();
        attempt.stop();
        if (failure == null) {
            String message = switch (reason) {
                case IDLE_TIMEOUT -> "SSH connection timed out while idle. Reconnect to continue.";
                case REMOTE_DISCONNECT -> "The SSH server disconnected. Reconnect to continue.";
                case TRANSPORT_ERROR -> diagnosticMapper.interruptedSession().message();
                default -> "SSH connection ended. Check connectivity and reconnect.";
            };
            log.info("SSH session closed reason={}. {}", reason, message);
            reportStatus(SshConnectionState.DISCONNECTED, message);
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
        forwardingActivity.recordForwardingFailure(attempt, event);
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
        if (attempt == currentAttempt) {
            communication.incoming(attempt, bytes, outputDisplayed);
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
            if (alternateScreen) commands.publishWatch(cz.auderis.audatty.mcp.api.McpWatch.Kind.OPERATOR_ATTENTION,
                    "ALTERNATE_SCREEN", "LOW", false);
            semanticModel.recordAlternateScreen(alternateScreen);
            statusConsumer.accept(new TerminalSessionStatus(currentState, currentState.name(), alternateScreen));
        }
    }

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
                        communication.outgoing(attempt, RawCommunicationPacketKind.OUTGOING_OTHER, bytes);
                    }
                }),
                intervalSeconds,
                intervalSeconds,
                TimeUnit.SECONDS);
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
