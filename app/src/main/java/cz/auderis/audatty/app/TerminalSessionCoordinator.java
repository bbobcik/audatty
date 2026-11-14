package cz.auderis.audatty.app;

import com.google.inject.Inject;
import cz.auderis.audatty.app.diagnostics.RawCommunicationCaptureBuffer;
import cz.auderis.audatty.app.diagnostics.RawCommunicationPacketKind;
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
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshPortForwardingKind;
import cz.auderis.audatty.ssh.SshPortForwardingRule;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SshShellSessionEvent;
import cz.auderis.audatty.ssh.SshShellSessionEventType;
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
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.time.Duration;
import java.util.function.Consumer;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Provides terminal session coordinator behavior for desktop application code.
 */

@Slf4j
public class TerminalSessionCoordinator implements McpTerminalInputTarget, AutoCloseable {

    private final TerminalPanel terminalPanel;
    private final SshShellSessionConnector connector;
    private final ExecutorService connectionExecutor;
    private final ScheduledExecutorService antiIdleExecutor;
    private final UserDiagnosticMapper diagnosticMapper;
    private final DefaultSessionSemanticModel semanticModel;
    private final TerminalFeaturePolicyService terminalFeaturePolicyService;
    private final RawCommunicationCaptureBuffer rawCommunicationCapture;
    private final SessionInputWriter inputWriter;
    private final SessionOutputQueue outputQueue;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final List<String> failedForwardingRules = new CopyOnWriteArrayList<>();
    private volatile SshShellSession activeSession;
    private volatile SshConnectionParameters pendingParameters;
    private volatile SshConnectionParameters reconnectParameters;
    private volatile ScheduledFuture<?> antiIdleTask;
    private volatile Consumer<TerminalSessionStatus> statusConsumer = ignored -> {
    };
    private volatile Consumer<UserDiagnostic> diagnosticConsumer = ignored -> {
    };
    private volatile TerminalClipboardRequestHandler clipboardRequestHandler = TerminalClipboardRequestHandler.DENY;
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
        this.terminalPanel = terminalPanel;
        this.connector = connector;
        this.diagnosticMapper = new UserDiagnosticMapper();
        this.semanticModel = new DefaultSessionSemanticModel();
        this.terminalFeaturePolicyService = terminalFeaturePolicyService == null
                ? new DefaultTerminalFeaturePolicyService()
                : terminalFeaturePolicyService;
        this.rawCommunicationCapture = new RawCommunicationCaptureBuffer();
        this.connectionExecutor = Executors.newSingleThreadExecutor(Thread.ofVirtual()
                                                                          .name("audatty-connector-", 0)
                                                                          .factory());
        this.antiIdleExecutor = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual()
                                                                                 .name("audatty-anti-idle-", 0)
                                                                                 .factory());
        this.inputWriter = new SessionInputWriter(SessionInputWriter.DEFAULT_CAPACITY, this::handleWriteFailure);
        this.outputQueue = new SessionOutputQueue(this::applyOutput, this::publishOutputState);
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
        });
        terminalPanel.addSemanticEventListener(this::handleTerminalSemanticEvent);
        terminalPanel.addFocusStateListener(semanticModel::recordTerminalFocus);
        terminalPanel.addPasteActivityListener(activity -> semanticModel.recordLocalActivity(
                SessionLocalActivityType.PASTE,
                "terminal-panel",
                pasteActivityAttributes(activity)));
        terminalPanel.addSizeListener(size -> {
            semanticModel.recordTerminalSize(size);
            SshShellSession session = activeSession;
            if (session != null) {
                inputWriter.resize(session, size);
            }
        });
    }

    /**
     * Reports a failed queued write unless the session was already replaced or
     * closed.
     */
    private void handleWriteFailure(SshShellSession session, IOException exception) {
        if (session != activeSession) {
            log.debug("Ignoring SSH write failure for inactive session", exception);
            return;
        }
        SshConnectionParameters parameters = reconnectParameters;
        log.error("Writing terminal input to SSH failed host={} port={} username={}",
                parameters == null ? "" : parameters.host(),
                parameters == null ? -1 : parameters.port(),
                parameters == null ? "" : parameters.username(),
                exception);
        reportFailure(exception);
    }

    /**
     * Handles the handle terminal semantic event event for the current state.
     */
    private void handleTerminalSemanticEvent(TerminalSemanticEvent event) {
        if (event.type() == TerminalSemanticEventType.CLIPBOARD_REQUEST) {
            TerminalSemanticEvent sanitizedEvent = sanitizedClipboardEvent(event);
            semanticModel.acceptTerminalEvent(sanitizedEvent);
            SessionPolicyContext context = semanticModel.policyContext();
            TerminalFeaturePolicyDecision decision = terminalFeaturePolicyService.decideClipboardRequest(sanitizedEvent, context);
            recordPolicyDecision(decision, sanitizedEvent, context);
            if (decision.outcome() == TerminalFeaturePolicyOutcome.ALLOW) {
                processClipboardRequest(event);
            }
        } else if (event.type() == TerminalSemanticEventType.HYPERLINK) {
            semanticModel.acceptTerminalEvent(event);
            SessionPolicyContext context = semanticModel.policyContext();
            recordPolicyDecision(terminalFeaturePolicyService.decideHyperlink(event, context), event, context);
        } else {
            semanticModel.acceptTerminalEvent(event);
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

    void setClipboardRequestHandler(TerminalClipboardRequestHandler clipboardRequestHandler) {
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
        if (closed.get()) {
            log.debug("Ignoring connect request for closed session coordinator");
            return;
        }
        if (currentState == SshConnectionState.CONNECTING || currentState == SshConnectionState.DISCONNECTING) {
            log.debug("Ignoring connect request while state is {}", currentState);
            return;
        }
        pendingParameters = parameters;
        semanticModel.setRemoteHost(parameters.host());
        reportStatus(SshConnectionState.CONNECTING, "CONNECTING");
        log.info(
                "SSH session connect requested host={} port={} username={} authentication={}",
                parameters.host(),
                parameters.port(),
                parameters.username(),
                authenticationKind(parameters));
        log.trace("Queueing SSH connection to {}:{} as {}", parameters.host(), parameters.port(), parameters.username());
        failedForwardingRules.clear();
        connectionExecutor.submit(() -> {
            try {
                TerminalSize initialSize = terminalPanel.currentTerminalSize();
                semanticModel.recordTerminalSize(initialSize);
                SshShellSession session = connector.connect(parameters, initialSize, this::handleEvent);
                activeSession = session;
                if (closed.get()) {
                    log.info("Closing SSH session that finished connecting after its coordinator was closed");
                    activeSession = null;
                    session.close();
                }
            } catch (Exception exception) {
                log.error("SSH connection failed host={} port={} username={}",
                        parameters.host(),
                        parameters.port(),
                        parameters.username(),
                        exception);
                reportFailure(exception);
            }
        });
    }

    /**
     * Handles the reconnect operation.
     */
    public void reconnect() {
        SshConnectionParameters parameters = reconnectParameters;
        if (parameters == null || !canReconnect()) {
            log.debug("SSH reconnect requested without suitable previous connection");
            return;
        }
        semanticModel.recordReconnectRequested();
        SshShellSession session = activeSession;
        if (session == null) {
            connect(parameters);
            return;
        }
        stopAntiIdle();
        reportStatus(SshConnectionState.DISCONNECTING, "DISCONNECTING");
        connectionExecutor.submit(() -> {
            try {
                session.close();
                activeSession = null;
                if (!closed.get()) {
                    SwingUtilities.invokeLater(() -> connect(parameters));
                }
            } catch (Exception exception) {
                log.error("SSH reconnect disconnect step failed host={} port={} username={}",
                        parameters.host(),
                        parameters.port(),
                        parameters.username(),
                        exception);
                reportFailure(exception);
            }
        });
    }

    /**
     * Returns whether can reconnect is true for the current state.
     */
    public boolean canReconnect() {
        return reconnectParameters != null
                && currentState != SshConnectionState.CONNECTING
                && currentState != SshConnectionState.DISCONNECTING;
    }

    /**
     * Returns whether can connect is true for the current state.
     */
    public boolean canConnect() {
        return currentState != SshConnectionState.CONNECTING
                && currentState != SshConnectionState.DISCONNECTING
                && currentState != SshConnectionState.CONNECTED;
    }

    /**
     * Returns whether can disconnect is true for the current state.
     */
    public boolean canDisconnect() {
        return activeSession != null && currentState == SshConnectionState.CONNECTED;
    }

    /**
     * Returns whether replay input sequence is true for the current state.
     */
    public boolean replayInputSequence(String text) {
        boolean emitted = terminalPanel.emitPasteText(text);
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
        String encodedPayload = event.attributes()
                                     .getOrDefault("encodedPayload", "");
        try {
            String text = new String(Base64.getDecoder()
                                           .decode(encodedPayload), StandardCharsets.UTF_8);
            TerminalClipboardRequest request = new TerminalClipboardRequest(
                    event.attributes()
                         .getOrDefault("selection", ""),
                    text,
                    parseInteger(event.attributes()
                                      .get("encodedBytes")));
            boolean approved = clipboardRequestHandler.approve(request);
            recordClipboardRequestActivity(
                    approved ? "ALLOW" : "DENY",
                    approved ? "clipboard.remote-write.approved" : "clipboard.remote-write.rejected",
                    request);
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
        SshShellSession session = activeSession;
        if (session == null) {
            log.debug("SSH session disconnect requested with no active session");
            return;
        }
        log.info("SSH session disconnect requested host={} port={} username={}",
                reconnectParameters == null ? "" : reconnectParameters.host(),
                reconnectParameters == null ? -1 : reconnectParameters.port(),
                reconnectParameters == null ? "" : reconnectParameters.username());
        stopAntiIdle();
        reportStatus(SshConnectionState.DISCONNECTING, "DISCONNECTING");
        connectionExecutor.submit(() -> {
            try {
                session.close();
                activeSession = null;
                reportStatus(SshConnectionState.DISCONNECTED, "DISCONNECTED");
            } catch (Exception exception) {
                SshConnectionParameters parameters = reconnectParameters;
                log.error("SSH disconnect failed host={} port={} username={}",
                        parameters == null ? "" : parameters.host(),
                        parameters == null ? -1 : parameters.port(),
                        parameters == null ? "" : parameters.username(),
                        exception);
                reportFailure(exception);
            }
        });
    }

    /**
     * Disconnects the active session and releases the coordinator's connection,
     * anti-idle, and input-writer threads.
     * Queued disconnect work still completes; later connect requests are
     * ignored.
     */
    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        log.info("Terminal session coordinator closing");
        outputQueue.close();
        disconnect();
        connectionExecutor.shutdown();
        antiIdleExecutor.shutdownNow();
        inputWriter.close();
    }

    /**
     * Returns whether {@link #close()} was called.
     */
    public boolean isClosed() {
        return closed.get();
    }

    /**
     * Waits until previously queued terminal input was written to the session.
     */
    boolean awaitInputWritten(Duration timeout) {
        return inputWriter.awaitIdle(timeout);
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
        currentState = state;
        semanticModel.recordConnectionState(state.name());
        SwingUtilities.invokeLater(() -> {
            lastAlternateScreen = terminalPanel.alternateScreen();
            semanticModel.recordAlternateScreen(lastAlternateScreen);
            statusConsumer.accept(new TerminalSessionStatus(state, message, lastAlternateScreen));
        });
    }

    /**
     * Coordinates the report failure helper behavior for the surrounding workflow.
     */
    private void reportFailure(Exception exception) {
        stopAntiIdle();
        UserDiagnostic diagnostic = diagnosticMapper.map(exception);
        reportDiagnostic(diagnostic);
        reportStatus(SshConnectionState.FAILED, "FAILED: " + diagnostic.message());
    }

    private void reportDiagnostic(UserDiagnostic diagnostic) {
        SwingUtilities.invokeLater(() -> diagnosticConsumer.accept(diagnostic));
    }

    /**
     * Returns whether send sensitive text is true for the current state.
     */
    public boolean sendSensitiveText(char[] text) {
        if (text == null || text.length == 0) {
            return false;
        }
        byte[] bytes = encodeSensitiveText(text);
        try {
            boolean emitted = writeInput(bytes, false, RawCommunicationPacketKind.OUTGOING_SENSITIVE);
            if (emitted) {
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
    private byte[] encodeSensitiveText(char[] text) {
        ByteBuffer byteBuffer = StandardCharsets.UTF_8.encode(CharBuffer.wrap(text));
        byte[] bytes = new byte[byteBuffer.remaining()];
        byteBuffer.get(bytes);
        return bytes;
    }

    /**
     * Writes the write input data to the current target.
     */
    private boolean writeInput(byte[] bytes, boolean commandEditingCandidate, RawCommunicationPacketKind packetKind) {
        SshShellSession session = activeSession;
        if (session == null || session.state() != SshConnectionState.CONNECTED) {
            log.trace(
                    "Dropping {} byte(s) of terminal input because session is {}",
                    bytes.length,
                    session == null ? "absent" : session.state());
            return false;
        }
        if (!inputWriter.write(session, bytes)) {
            log.warn("Dropping {} byte(s) of terminal input because the SSH input queue is full or closed", bytes.length);
            return false;
        }
        rawCommunicationCapture.captureOutgoing(packetKind, bytes);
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
    public boolean sendMcpText(String text) {
        if (text == null || text.isEmpty()) {
            log.debug("MCP terminal text input rejected because text is empty");
            return false;
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        boolean emitted = writeInput(bytes, true, RawCommunicationPacketKind.OUTGOING_OTHER);
        if (emitted) {
            Map<String, String> attributes = new LinkedHashMap<>();
            attributes.put("characters", Integer.toString(text.length()));
            attributes.put("lines", Integer.toString(lineCount(text)));
            attributes.put("encodedBytes", Integer.toString(bytes.length));
            semanticModel.recordLocalActivity(SessionLocalActivityType.MCP_TERMINAL_INPUT, "mcp-text", attributes);
        }
        log.info("MCP terminal text input completed emitted={} characters={} bytes={}",
                emitted,
                text.length(),
                bytes.length);
        return emitted;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean sendMcpKeys(List<String> keyNames) {
        if (keyNames == null || keyNames.isEmpty()) {
            log.debug("MCP terminal key input rejected because no keys were provided");
            return false;
        }
        byte[] bytes = encodeMcpKeys(keyNames);
        if (bytes.length == 0) {
            log.debug("MCP terminal key input rejected because no supported keys were provided keyCount={}", keyNames.size());
            return false;
        }
        boolean emitted = writeInput(bytes, true, RawCommunicationPacketKind.OUTGOING_OTHER);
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
        return writeInput(bytes, source != TerminalInputSource.TERMINAL_REPLY, packetKind(source));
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
    private void handleEvent(SshShellSessionEvent event) {
        if (event.type() == SshShellSessionEventType.OUTPUT) {
            outputQueue.accept(event.bytes());
        } else if (event.type() == SshShellSessionEventType.STATE) {
            log.info("SSH session state changed to {}", event.message());
            SshConnectionState state = parseState(event.message());
            reportStatus(state, state.name());
            if (SshConnectionState.CONNECTED.name()
                                            .equals(event.message())) {
                reconnectParameters = reconnectableParameters(pendingParameters);
                recordPortForwardingActivity(pendingParameters);
                startAntiIdle(pendingParameters);
                SwingUtilities.invokeLater(terminalPanel::requestFocusInWindow);
            }
        } else if (event.type() == SshShellSessionEventType.CONNECTION_STEP) {
            recordForwardingFailure(event);
            semanticModel.recordConnectionStep(
                    event.attributes()
                         .getOrDefault("step", event.message()),
                    event.attributes()
                         .getOrDefault("status", ""),
                    "ssh-session",
                    event.attributes()
                         .getOrDefault("detail", ""));
        } else if (event.type() == SshShellSessionEventType.FAILURE) {
            log.warn("SSH session failure reported: {}", event.message());
            stopAntiIdle();
            UserDiagnostic diagnostic = diagnosticMapper.mapMessage(event.message());
            reportDiagnostic(diagnostic);
            reportStatus(SshConnectionState.FAILED, "FAILED: " + diagnostic.message());
        } else if (event.type() == SshShellSessionEventType.CLOSED) {
            log.info("SSH session channel closed");
            stopAntiIdle();
            activeSession = null;
            reportStatus(SshConnectionState.DISCONNECTED, "REMOTE CLOSED");
        }
    }

    private void applyOutput(byte[] bytes) {
        semanticModel.recordBytesReceived(bytes.length);
        final boolean outputDisplayed = terminalPanel.acceptOutput(bytes);
        rawCommunicationCapture.captureIncoming(bytes, outputDisplayed);
    }

    private void publishOutputState() {
        boolean alternateScreen = terminalPanel.alternateScreen();
        if (!closed.get() && alternateScreen != lastAlternateScreen) {
            lastAlternateScreen = alternateScreen;
            semanticModel.recordAlternateScreen(alternateScreen);
            statusConsumer.accept(new TerminalSessionStatus(currentState, currentState.name(), alternateScreen));
        }
    }

    /**
     * Surfaces a port-forwarding rule that could not be started as a
     * non-fatal diagnostic for that rule.
     */
    private void recordForwardingFailure(SshShellSessionEvent event) {
        final Map<String, String> attributes = event.attributes();
        if (!SshShellSessionEvent.PORT_FORWARDING_STEP.equals(attributes.get("step"))
                || !"FAILED".equals(attributes.get("status"))) {
            return;
        }
        final String rule = attributes.getOrDefault("rule", "");
        failedForwardingRules.add(rule);
        reportDiagnostic(new UserDiagnostic(
                "Port Forwarding Failure",
                "Forwarding rule '" + rule + "' could not be started: " + attributes.getOrDefault("detail", "")));
    }

    /**
     * Coordinates the start anti idle helper behavior for the surrounding workflow.
     */
    private void startAntiIdle(SshConnectionParameters parameters) {
        stopAntiIdle();
        if (parameters == null || !parameters.antiIdlePolicy()
                                             .canEmit()) {
            log.debug("SSH shell anti-idle disabled for current session");
            return;
        }
        long intervalSeconds = parameters.antiIdlePolicy()
                                         .interval()
                                         .toSeconds();
        byte[] bytes = parameters.antiIdlePolicy()
                                 .encodedSequence();
        log.info("SSH shell anti-idle started intervalSeconds={} bytes={}", intervalSeconds, bytes.length);
        antiIdleTask = antiIdleExecutor.scheduleAtFixedRate(
                () -> emitAntiIdle(bytes),
                intervalSeconds,
                intervalSeconds,
                TimeUnit.SECONDS);
    }

    /**
     * Emits the emit anti idle event after applying bounds and policy rules.
     */
    private void emitAntiIdle(byte[] bytes) {
        SshShellSession session = activeSession;
        if (session == null || session.state() != SshConnectionState.CONNECTED) {
            log.debug("Skipping SSH shell anti-idle because session is {}", session == null ? "absent" : session.state());
            return;
        }
        log.trace("Emitting SSH shell anti-idle bytes={}", bytes.length);
        if (inputWriter.write(session, bytes)) {
            rawCommunicationCapture.captureOutgoing(RawCommunicationPacketKind.OUTGOING_OTHER, bytes);
        }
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
    private void recordPortForwardingActivity(SshConnectionParameters parameters) {
        if (parameters == null) {
            return;
        }
        long enabledRules = parameters.portForwardingRules()
                                      .stream()
                                      .filter(SshPortForwardingRule::enabled)
                                      .count();
        if (enabledRules == 0) {
            return;
        }
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("enabledRules", Long.toString(enabledRules));
        attributes.put("localRules", Long.toString(countForwardingRules(parameters, SshPortForwardingKind.LOCAL)));
        attributes.put("remoteRules", Long.toString(countForwardingRules(parameters, SshPortForwardingKind.REMOTE)));
        attributes.put("dynamicRules", Long.toString(countForwardingRules(parameters, SshPortForwardingKind.DYNAMIC)));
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

    /**
     * Coordinates the count forwarding rules helper behavior for the surrounding workflow.
     */
    private long countForwardingRules(SshConnectionParameters parameters, SshPortForwardingKind kind) {
        return parameters.portForwardingRules()
                         .stream()
                         .filter(SshPortForwardingRule::enabled)
                         .filter(rule -> rule.kind() == kind)
                         .count();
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
     * Coordinates the authentication kind helper behavior for the surrounding workflow.
     */
    private String authenticationKind(SshConnectionParameters parameters) {
        return switch (parameters.authentication()) {
            case SshAuthentication.Password ignored -> "password";
            case SshAuthentication.PublicKeyFile ignored -> "public-key";
        };
    }

    /**
     * Parses the parse state value from user or protocol input.
     */
    private SshConnectionState parseState(String message) {
        try {
            return SshConnectionState.valueOf(message);
        } catch (IllegalArgumentException exception) {
            log.debug("Mapping unknown SSH connection state to FAILED message={}", message, exception);
            return SshConnectionState.FAILED;
        }
    }

    /**
     * Returns parameters that can be reused for reconnect without prompting.
     * Password sessions are not reconnectable because the password is not
     * retained; public-key sessions keep their anti-idle, keepalive, and
     * port-forwarding settings.
     */
    static SshConnectionParameters reconnectableParameters(SshConnectionParameters parameters) {
        if (parameters == null) {
            return null;
        }
        return switch (parameters.authentication()) {
            case SshAuthentication.Password ignored -> null;
            case SshAuthentication.PublicKeyFile publicKey -> new SshConnectionParameters(
                    parameters.host(),
                    parameters.port(),
                    parameters.username(),
                    new SshAuthentication.PublicKeyFile(publicKey.privateKeyFile()),
                    parameters.antiIdlePolicy(),
                    parameters.keepalivePolicy(),
                    parameters.portForwardingRules());
        };
    }
}
