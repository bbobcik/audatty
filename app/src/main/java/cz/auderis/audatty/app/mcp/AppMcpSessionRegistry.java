package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.app.session.McpTerminalInputTarget;
import cz.auderis.audatty.app.session.PrintableCommand;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.session.TerminalSessionCoordinator;
import cz.auderis.audatty.app.sftp.SftpTransferActivity;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.mcp.api.McpCommandEvidence;
import cz.auderis.audatty.mcp.api.McpStagedCommand;
import com.google.inject.Singleton;
import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpRequestContext;
import cz.auderis.audatty.app.semantic.SessionSemanticStateSource;
import cz.auderis.audatty.mcp.api.McpActiveSessionSource;
import cz.auderis.audatty.mcp.api.McpActiveSessionSummary;
import cz.auderis.audatty.mcp.api.McpCommandWaitResult;
import cz.auderis.audatty.mcp.api.McpControlGrantResult;
import cz.auderis.audatty.mcp.api.McpInternalLogEntry;
import cz.auderis.audatty.mcp.api.McpSessionSemanticSnapshot;
import cz.auderis.audatty.mcp.api.McpSessionDiagnostics;
import cz.auderis.audatty.mcp.api.McpSessionOperationResult;
import cz.auderis.audatty.mcp.api.McpTerminalHealth;
import cz.auderis.audatty.mcp.api.McpTerminalInputResult;
import cz.auderis.audatty.ssh.SshConnectionState;
import lombok.extern.slf4j.Slf4j;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * Provides app mcp session registry behavior for desktop application code.
 */

@Singleton
@Slf4j
public final class AppMcpSessionRegistry implements McpActiveSessionSource {

    private final Map<String, RegisteredMcpSession> sessions = new ConcurrentHashMap<>();
    private final Object controlLock = new Object();
    private final McpWatchService watches = new McpWatchService(java.time.Clock.systemUTC());

    McpWatchService watches() { return watches; }

    public void registerWatch(String sessionId, String operationId, java.util.function.Predicate<McpClientIdentity> permitted) {
        watches.register(sessionId, operationId, permitted);
    }

    public void publishWatch(String sessionId, cz.auderis.audatty.mcp.api.McpWatch.Event event) {
        watches.publish(sessionId, event);
    }

    public BooleanSupplier incidentHandoffGuard(String sessionId, McpClientIdentity client) {
        var state = visibleSession(sessionId);
        var permit = permitSession(sessionId, client);
        if (state == null || permit == null || !(state.terminalInputTarget() instanceof TerminalSessionCoordinator coordinator)) {
            return () -> false;
        }
        var attempt = coordinator.captureEvidenceTarget();
        return () -> permit.isCurrent() && sessions.containsKey(sessionId) && attempt.getAsBoolean();
    }

    public boolean shareWatch(String sessionId, String operationId, McpClientIdentity recipient,
                       TerminalSessionCoordinator coordinator) {
        var permit = permitSession(sessionId, recipient);
        if (permit == null) return false;
        var attempt = coordinator.captureEvidenceTarget();
        watches.register(sessionId, operationId, client -> client == recipient && permit.isCurrent()
                && sessions.containsKey(sessionId) && attempt.getAsBoolean());
        return true;
    }
    private final McpStagedCommandService stagedCommands = new McpStagedCommandService(java.time.Clock.systemUTC());
    private volatile java.util.function.BiConsumer<McpStagedCommand.Request, McpStagedCommand.Result> stagePresenter;

    public record DevJobTarget(String sessionId, cz.auderis.audatty.ssh.SshConnectionParameters parameters,
                        String fingerprint, BooleanSupplier permitted, BooleanSupplier receiptPermitted) {}

    public DevJobTarget devJobTarget(String sessionId, McpClientIdentity client) {
        var state = visibleSession(sessionId);
        var profile = state == null ? null : visibleProfile(state);
        if (profile == null || !profile.target().preset().allowsDirectInput()
                || !state.savedServerId().equals(System.getProperty("audatty.devjob.fixtureProfileId"))
                || !(state.terminalInputTarget() instanceof TerminalSessionCoordinator coordinator)) {
            return null;
        }
        var grant = controlGuard(sessionId, client);
        if (!grant.getAsBoolean()) return null;
        var execution = coordinator.executionContext();
        var binding = execution.binding().orElse(null);
        var parameters = coordinator.developmentJobParameters();
        if (binding == null || parameters == null || parameters.reviewedRoute() != null
                || !binding.host().equals(parameters.host()) || binding.port() != parameters.port()
                || !binding.account().equals(parameters.username())
                || execution.environment() != ExecutionContext.Environment.DEVELOPMENT) return null;
        var current = coordinator.captureInputTarget();
        var receiptPermit = permitSession(sessionId, client);
        if (receiptPermit == null) return null;
        return new DevJobTarget(sessionId, parameters, binding.hostKey().identity().keyDetails().fingerprint(),
                () -> grant.getAsBoolean() && current.getAsBoolean(), receiptPermit::isCurrent);
    }

    McpStagedCommandService stagedCommands() {
        return stagedCommands;
    }

    public McpStagedCommand.Result submitStagedCommand(String id, String command) { return stagedCommands.submit(id, command); }
    public java.util.concurrent.CompletionStage<McpStagedCommand.Result> stagedCommandDelivery(String id) { return stagedCommands.delivered(id); }
    public void declineStagedCommand(String id) { stagedCommands.decline(id); }

    public void setStagePresenter(java.util.function.BiConsumer<McpStagedCommand.Request, McpStagedCommand.Result> presenter) {
        stagePresenter = presenter;
    }

    McpStagedCommand.Result stageCommand(McpStagedCommand.Request request, McpClientIdentity client) {
        var state = visibleSession(request.sessionId());
        var presenter = stagePresenter;
        var granted = controlGuard(request.sessionId(), client);
        if (presenter == null || state == null || !terminalDenial(state, true, granted).isEmpty()
                || !(state.terminalInputTarget() instanceof TerminalSessionCoordinator coordinator)) {
            return new McpStagedCommand.Result("", "", McpStagedCommand.Status.UNAVAILABLE, "CONTROL_GRANT_REQUIRED",
                    OperationDiagnostics.report(log, "Stage command", "CONTROL_GRANT_REQUIRED",
                            "Select an eligible connected session and request control."));
        }
        var prompt = coordinator.captureStagedCommandGuard();
        BooleanSupplier current = () -> granted.getAsBoolean() && prompt.getAsBoolean();
        var result = stagedCommands.stage(request, client, current,
                (id, text) -> {
                    var receipt = issueCommandReceipt(state, id, client);
                    if (receipt == null) return java.util.concurrent.CompletableFuture.completedFuture(false);
                    var capture = coordinator.captureEvidenceTarget();
                    return coordinator.submitStagedCommand(text, id, current, receipt).thenApply(written -> {
                        if (written) registerEvidence(request.sessionId(), id, client, coordinator, capture);
                        return written;
                    });
                });
        if (result.status() == McpStagedCommand.Status.STAGED) {
            presenter.accept(request, result);
        }
        return result;
    }

    private final McpCommandEvidenceService evidence = new McpCommandEvidenceService(java.time.Clock.systemUTC());

    McpCommandEvidenceService evidence() {
        return evidence;
    }

    public void registerOperationEvidence(McpCommandEvidence.Ref ref, McpClientIdentity client, BooleanSupplier permitted) {
        evidence.register(ref, client, permitted);
    }

    public java.util.Optional<McpCommandEvidence.Ref> approveEvidence(McpCommandEvidence.Ref ref, String text,
            McpClientIdentity client, Integer exitStatus, boolean truncated, String source, String confidence, Instant observedAt) {
        return evidence.approve(ref, text, client, exitStatus, truncated, source, confidence, observedAt);
    }

    public McpCommandEvidence.Result readApprovedEvidence(McpCommandEvidence.Ref ref, McpClientIdentity client) {
        return evidence.read(ref, client);
    }

    McpCommandEvidence.Result readEvidence(
            McpCommandEvidence.Ref ref, McpClientIdentity client) {
        var result = evidence.read(ref, client);
        if (result.status() != McpCommandEvidence.Status.PENDING_REVIEW) {
            return result;
        }
        var state = visibleSession(ref.sessionId());
        if (state != null && state.terminalInputTarget() instanceof TerminalSessionCoordinator coordinator) {
            String availability = coordinator.commandOutputRangeUnavailable(ref.operationId()) ? "RANGE_EVICTED"
                    : coordinator.hasEvidenceAnchor(ref.operationId()) ? "REVIEW_REQUIRED"
                    : commandReceipts.evidenceAvailability(ref.operationId());
            result = evidence.read(ref, client);
            if (result.status() == McpCommandEvidence.Status.PENDING_REVIEW) {
                var status = availability.equals("RANGE_EVICTED") ? McpCommandEvidence.Status.RANGE_UNAVAILABLE : result.status();
                return new McpCommandEvidence.Result(status, ref, "", null, "", "", false, null, availability);
            }
        }
        return result;
    }

    public McpClientIdentity evidenceRecipient(String sessionId) {
        synchronized (controlLock) {
            expireControl();
            return controllingSessionId.equals(sessionId) ? controllingClient : null;
        }
    }

    public void registerEvidence(String sessionId, String operationId, McpClientIdentity recipient,
                          TerminalSessionCoordinator coordinator) {
        registerEvidence(sessionId, operationId, recipient, coordinator, coordinator.captureEvidenceTarget());
    }

    private void registerEvidence(String sessionId, String operationId, McpClientIdentity recipient,
                                  TerminalSessionCoordinator coordinator, BooleanSupplier attempt) {
        var permit = permitSession(sessionId, recipient);
        if (permit != null && attempt.getAsBoolean()) {
            watches.register(sessionId, operationId, client -> client == recipient && permit.isCurrent()
                    && sessions.containsKey(sessionId) && attempt.getAsBoolean());
            evidence.register(new McpCommandEvidence.Ref(sessionId, operationId, ""),
                    recipient, () -> permit.isCurrent() && sessions.containsKey(sessionId),
                    () -> attempt.getAsBoolean() && coordinator.terminalEvidenceAvailable());
        }
    }

    private final AppMcpProfileAuthority authority = new AppMcpProfileAuthority();
    private final ArrayDeque<SessionDiagnostic> diagnosticEvents = new ArrayDeque<>();
    private final Clock clock;
    private final McpCommandReceiptStore commandReceipts;
    private final SftpSessionActivityStore sftpActivity;
    private String controllingSessionId = "";
    private String controllingClientId = "";
    private McpClientIdentity controllingClient;
    private AppMcpProfileAuthority.Permit controlPermit;
    private Instant controlExpiresAt;
    private static final Duration CONTROL_LIFETIME = Duration.ofMinutes(5);

    public AppMcpSessionRegistry() {
        this(Clock.systemUTC());
    }

    AppMcpSessionRegistry(Clock clock) {
        this.clock = clock;
        this.commandReceipts = new McpCommandReceiptStore(clock);
        this.sftpActivity = new SftpSessionActivityStore(clock);
    }

    public void register(String sessionId, String savedServerId, String title, String remoteHost, int remotePort, String username) {
        remove(sessionId);
        var profile = authority.currentProfile(savedServerId);
        sessions.put(sessionId, new RegisteredMcpSession(
                sessionId,
                savedServerId,
                title,
                remoteHost,
                remotePort,
                username,
                Instant.now(clock),
                SshConnectionState.DISCONNECTED.name(),
                profile == null ? null : profile.identity(),
                false,
                false,
                false,
                null,
                null));
    }

    public void replaceProfiles(Map<String, AppMcpProfileAuthority.Target> targets) {
        synchronized (controlLock) {
            authority.replaceProfiles(targets);
            expireControl();
        }
    }

    AppMcpProfileAuthority.Profile visibleProfile(String profileId) {
        return McpRequestContext.permitsRead() ? authority.visibleProfile(normalize(profileId)) : null;
    }

    AppMcpProfileAuthority.Permit permitProfile(String profileId, McpClientIdentity client) {
        return authority.permit(visibleProfile(profileId), client);
    }

    private AppMcpProfileAuthority.Profile visibleProfile(RegisteredMcpSession state) {
        if (state == null) {
            return null;
        }
        var profile = visibleProfile(state.savedServerId());
        return profile != null && profile.identity() == state.profileIdentity()
                && profile.target().matches(state.remoteHost(), state.remotePort(), state.username())
                ? profile : null;
    }

    private RegisteredMcpSession visibleSession(String sessionId) {
        RegisteredMcpSession state = sessions.get(normalize(sessionId));
        return visibleProfile(state) == null ? null : state;
    }

    public void updateStatus(
            String sessionId,
            SshConnectionState connectionState,
            boolean alternateScreen,
            boolean specialKeyMode
    ) {
        if (connectionState != SshConnectionState.CONNECTED) sftpActivity.invalidate(sessionId);
        synchronized (controlLock) {
            sessions.computeIfPresent(sessionId, (ignored, state) -> {
                if (!state.connectionState().equals(connectionState.name()) && visibleProfile(state) != null) {
                    if (diagnosticEvents.size() == 200) {
                        diagnosticEvents.removeFirst();
                    }
                    diagnosticEvents.addLast(new SessionDiagnostic(sessionId, clock.instant(), connectionState));
                }
                return state.withStatus(connectionState.name(), alternateScreen, specialKeyMode);
            });
        }
    }

    /**
     * Selects the select target.
     */
    public void select(String sessionId) {
        sessions.replaceAll((ignored, state) -> state.withSelected(state.sessionId()
                                                                        .equals(sessionId)));
    }

    /**
     * Handles the update semantic state source operation.
     */
    public void updateSemanticStateSource(String sessionId, SessionSemanticStateSource semanticStateSource) {
        sessions.computeIfPresent(sessionId, (ignored, state) -> state.withSemanticStateSource(semanticStateSource));
    }

    /**
     * Handles the update terminal input target operation.
     */
    public void updateTerminalInputTarget(String sessionId, McpTerminalInputTarget inputTarget) {
        if (inputTarget instanceof TerminalSessionCoordinator coordinator) coordinator.setCompletedCommandLookup(commandReceipts::completed);
        sessions.computeIfPresent(sessionId, (ignored, state) -> state.withTerminalInputTarget(inputTarget));
    }

    /**
     * Handles the remove operation.
     */
    public void remove(String sessionId) {
        sftpActivity.invalidate(sessionId);
        synchronized (controlLock) {
            sessions.remove(sessionId);
            diagnosticEvents.removeIf(event -> event.sessionId().equals(sessionId));
            if (controllingSessionId.equals(sessionId)) {
                log.info("MCP control grant released because session was removed sessionId={} clientId={}",
                        controllingSessionId,
                        controllingClientId);
                clearControl();
            }
        }
    }

    /**
     * Requests the request control result from the owning component.
     */
    public McpControlGrantResult requestControl(String sessionId, McpClientIdentity client) {
        String safeSessionId = normalize(sessionId);
        String safeClientId = client == null ? "" : client.id();
        log.info("MCP control grant requested sessionId={} clientId={}", safeSessionId, safeClientId);
        synchronized (controlLock) {
            expireControl();
            if (client == null || !client.allowsControl()) {
                return grantDenied("AUTHENTICATED_CLIENT_REQUIRED", safeSessionId, safeClientId);
            }
            var profile = visibleProfile(sessions.get(safeSessionId));
            if (profile == null) {
                return grantDenied("SESSION_NOT_FOUND", safeSessionId, safeClientId);
            }
            var permit = authority.permit(profile, client);
            if (permit == null) {
                return grantDenied("CAPABILITY_DENIED", safeSessionId, safeClientId);
            }
            if (controlPermit == null) {
                controlPermit = permit;
                controlExpiresAt = clock.instant().plus(CONTROL_LIFETIME);
                controllingSessionId = safeSessionId;
                controllingClientId = safeClientId;
                controllingClient = client;
                log.info("MCP control grant accepted sessionId={} clientId={}", safeSessionId, safeClientId);
                return new McpControlGrantResult(true, "GRANTED", safeSessionId, safeClientId, controllingClientId);
            }
            if (controllingSessionId.equals(safeSessionId) && controllingClient == client) {
                log.debug("MCP control grant reused sessionId={} clientId={}", safeSessionId, safeClientId);
                return new McpControlGrantResult(true, "ALREADY_GRANTED", safeSessionId, safeClientId, controllingClientId);
            }
            return new McpControlGrantResult(
                    false,
                    "CONTROL_GRANT_HELD_BY_OTHER_CLIENT",
                    safeSessionId,
                    safeClientId,
                    controllingSessionId.equals(safeSessionId) ? controllingClientId : "");
        }
    }

    private McpControlGrantResult grantDenied(String reason, String sessionId, String clientId) {
        log.info("MCP control grant denied sessionId={} clientId={} reason={}", sessionId, clientId, reason);
        return new McpControlGrantResult(false, reason, sessionId, clientId, "");
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * Releases the release control resource or grant.
     */
    public McpControlGrantResult releaseControl(String sessionId, McpClientIdentity client) {
        String safeSessionId = normalize(sessionId);
        String safeClientId = client == null ? "" : client.id();
        log.info("MCP control grant release requested sessionId={} clientId={}", safeSessionId, safeClientId);
        synchronized (controlLock) {
            expireControl();
            if (controlPermit != null && controllingSessionId.equals(safeSessionId) && controllingClient == client) {
                clearControl();
                log.info("MCP control grant released sessionId={} clientId={}", safeSessionId, safeClientId);
                return new McpControlGrantResult(false, "RELEASED", safeSessionId, safeClientId, "");
            }
            log.warn("MCP control grant release rejected sessionId={} clientId={} reason=CONTROL_GRANT_NOT_HELD",
                    safeSessionId,
                    safeClientId);
            return grantDenied("CONTROL_GRANT_NOT_HELD", safeSessionId, safeClientId);
        }
    }

    /**
     * Resets reset control grants state to its baseline behavior.
     */
    public void resetControlGrants() {
        synchronized (controlLock) {
            log.info("MCP control grants reset previousSessionId={} previousClientId={}", controllingSessionId, controllingClientId);
            authority.reset();
            clearControl();
        }
    }

    private void expireControl() {
        if (controlPermit != null && (!controlPermit.isCurrent() || !clock.instant().isBefore(controlExpiresAt))) {
            clearControl();
        }
    }

    private void clearControl() {
        controllingSessionId = "";
        controllingClientId = "";
        controllingClient = null;
        controlPermit = null;
        controlExpiresAt = null;
    }

    /**
     * Runs the run command operation and returns its result.
     */
    public McpTerminalInputResult runCommand(String sessionId, McpClientIdentity client, String command) {
        String safeCommand = command == null ? "" : command;
        String safeSessionId = normalize(sessionId);
        RegisteredMcpSession state = visibleSession(safeSessionId);
        if (state == null) {
            return new McpTerminalInputResult(false, "SESSION_NOT_FOUND", safeSessionId, 0, 0);
        }
        BooleanSupplier permitted = controlGuard(safeSessionId, client);
        var denied = directInputDenial(state, permitted);
        if (denied != null) return denied;
        if (state.terminalInputTarget() == null) {
            return new McpTerminalInputResult(false, "TERMINAL_INPUT_UNAVAILABLE", safeSessionId, 0, 0);
        }
        if (!PrintableCommand.isValid(safeCommand)) {
            return inputDenial(safeSessionId, "INVALID_COMMAND", "Provide one printable command of at most 4 KiB.");
        }
        var prompt = state.terminalInputTarget().captureStagedCommandGuard();
        if (!prompt.getAsBoolean()) {
            return inputDenial(safeSessionId, "IDLE_PROMPT_REQUIRED",
                    "Enable supported shell markers or use a permitted interactive input tool.");
        }
        String operationId = java.util.UUID.randomUUID().toString();
        var receipt = issueCommandReceipt(state, operationId, client);
        if (receipt == null) return inputDenial(safeSessionId, "CONTROL_GRANT_REQUIRED", "Request control of the current terminal session.");
        var coordinator = state.terminalInputTarget() instanceof TerminalSessionCoordinator terminal ? terminal : null;
        var capture = coordinator == null ? (BooleanSupplier) () -> false : coordinator.captureEvidenceTarget();
        boolean submitted = state.terminalInputTarget().submitMcpCommand(safeCommand, operationId,
                () -> permitted.getAsBoolean() && prompt.getAsBoolean(), receipt);
        if (submitted && coordinator != null) {
            registerEvidence(safeSessionId, operationId, client, coordinator, capture);
        }
        return new McpTerminalInputResult(
                submitted,
                submitted ? "SUBMITTED" : "COMMAND_NOT_SUBMITTED",
                safeSessionId,
                safeCommand.length(),
                0,
                operationId);
    }

    /**
     * Sends the send text payload through the configured path.
     */
    public McpTerminalInputResult sendText(String sessionId, McpClientIdentity client, String text) {
        String safeSessionId = normalize(sessionId);
        String safeClientId = client == null ? "" : client.id();
        RegisteredMcpSession state = visibleSession(safeSessionId);
        if (state == null) {
            log.warn("MCP terminal text rejected sessionId={} clientId={} reason=SESSION_NOT_FOUND", safeSessionId, safeClientId);
            return new McpTerminalInputResult(false, "SESSION_NOT_FOUND", safeSessionId, 0, 0);
        }
        BooleanSupplier permitted = controlGuard(safeSessionId, client);
        var denied = directInputDenial(state, permitted);
        if (denied != null) return denied;
        if (state.terminalInputTarget() == null) {
            log.warn("MCP terminal text rejected sessionId={} clientId={} reason=TERMINAL_INPUT_UNAVAILABLE", safeSessionId, safeClientId);
            return new McpTerminalInputResult(false, "TERMINAL_INPUT_UNAVAILABLE", safeSessionId, 0, 0);
        }
        String safeText = text == null ? "" : text;
        boolean emitted = state.terminalInputTarget()
                               .sendMcpText(safeText, permitted);
        int byteCount = safeText.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        return new McpTerminalInputResult(emitted, emitted ? "SENT" : "NOT_CONNECTED", safeSessionId, safeText.length(), byteCount);
    }

    private String terminalDenial(RegisteredMcpSession state, boolean staged, BooleanSupplier grant) {
        var profile = visibleProfile(state);
        return profile == null ? "CONTROL_GRANT_REQUIRED" : McpTerminalInputPolicy.denial(profile.target().preset(), staged, grant);
    }

    private McpTerminalInputResult directInputDenial(RegisteredMcpSession state, BooleanSupplier grant) {
        String reason = terminalDenial(state, false, grant);
        if (reason.isEmpty()) return null;
        return inputDenial(state.sessionId(), reason, McpTerminalInputPolicy.REVIEW_REQUIRED.equals(reason)
                ? McpTerminalInputPolicy.STAGE_COMMAND : "Request control of the current terminal session.");
    }

    private McpTerminalInputResult inputDenial(String sessionId, String reason, String message) {
        return new McpTerminalInputResult(false, reason, sessionId, 0, 0, "",
                OperationDiagnostics.report(log, "MCP terminal input", reason, message));
    }

    BooleanSupplier controlGuard(String sessionId, McpClientIdentity client) {
        synchronized (controlLock) {
            expireControl();
            AppMcpProfileAuthority.Permit granted = controlPermit;
            if (granted == null || !controllingSessionId.equals(sessionId) || controllingClient != client) {
                return () -> false;
            }
            return () -> {
                synchronized (controlLock) {
                    expireControl();
                    return controlPermit == granted;
                }
            };
        }
    }

    AppMcpProfileAuthority.Permit permitSession(String sessionId, McpClientIdentity client) {
        return authority.permit(visibleProfile(sessions.get(normalize(sessionId))), client);
    }

    public java.util.function.Consumer<SftpTransferActivity> captureSftpActivity(String sessionId,
                                                                         TerminalSessionCoordinator coordinator,
                                                                         Object attempt) {
        var state = visibleSession(sessionId);
        var profile = visibleProfile(state);
        if (profile == null || coordinator.verifiedSftpAttempt() != attempt) return ignored -> {};
        return sftpActivity.capture(sessionId, attempt, () -> coordinator.verifiedSftpAttempt() == attempt
                && authority.currentProfile(state.savedServerId()) == profile);
    }

    cz.auderis.audatty.mcp.api.McpSftpActivity.Result listSftpActivity(String sessionId, McpClientIdentity client) {
        var unavailable = new cz.auderis.audatty.mcp.api.McpSftpActivity.Result("UNAVAILABLE", List.of());
        var state = visibleSession(sessionId);
        if (client == null || !client.allowsControl() || state == null
                || !(state.terminalInputTarget() instanceof TerminalSessionCoordinator coordinator)) return unavailable;
        var attempt = coordinator.verifiedSftpAttempt();
        if (attempt == null) return unavailable;
        var profile = visibleProfile(state);
        if (profile == null) return unavailable;
        var events = sftpActivity.list(state.sessionId(), attempt);
        return client.allowsControl() && visibleProfile(state) == profile && coordinator.verifiedSftpAttempt() == attempt
                ? new cz.auderis.audatty.mcp.api.McpSftpActivity.Result("OK", events) : unavailable;
    }

    boolean canSeeSession(String sessionId) {
        return visibleSession(sessionId) != null;
    }

    /**
     * Sends the send paste payload through the configured path.
     */
    public McpTerminalInputResult sendPaste(String sessionId, McpClientIdentity client, String text) {
        String safeSessionId = normalize(sessionId);
        RegisteredMcpSession state = visibleSession(safeSessionId);
        if (state == null) {
            return new McpTerminalInputResult(false, "SESSION_NOT_FOUND", safeSessionId, 0, 0);
        }
        BooleanSupplier permitted = controlGuard(safeSessionId, client);
        var denied = directInputDenial(state, permitted);
        if (denied != null) return denied;
        if (state.terminalInputTarget() == null) {
            return new McpTerminalInputResult(false, "TERMINAL_INPUT_UNAVAILABLE", safeSessionId, 0, 0);
        }
        String safeText = text == null ? "" : text;
        boolean accepted = state.terminalInputTarget().sendMcpPaste(safeText, permitted);
        return new McpTerminalInputResult(accepted, accepted ? "SENT" : "PASTE_NOT_SENT", safeSessionId, safeText.length(), 0);
    }

    /**
     * Waits for wait for command state and returns a bounded result.
     */
    private McpCommandReceiptStore.Receipt issueCommandReceipt(RegisteredMcpSession state, String operationId,
                                                              McpClientIdentity client) {
        var permit = permitSession(state.sessionId(), client);
        if (permit == null) return null;
        var attempt = state.terminalInputTarget() instanceof TerminalSessionCoordinator coordinator
                ? coordinator.captureInputTarget()
                : (BooleanSupplier) () -> sessions.containsKey(state.sessionId());
        return commandReceipts.issue(operationId, state.sessionId(), client, permit::isCurrent, attempt);
    }

    public McpCommandWaitResult waitForCommand(String sessionId, String operationId, int timeoutMillis) {
        var client = McpRequestContext.permitsControl() ? McpRequestContext.identity() : null;
        return commandReceipts.await(normalize(sessionId), normalize(operationId), client, timeoutMillis);
    }

    McpSessionOperationResult cancelCommandWait(String sessionId, String operationId, McpClientIdentity client) {
        String session = normalize(sessionId);
        String operation = normalize(operationId);
        if (operation.isEmpty()) return new McpSessionOperationResult(false, "OPERATION_ID_REQUIRED", "", "", "", "");
        String reason = commandReceipts.cancel(session, operation, client, controlGuard(session, client));
        if ("UNAVAILABLE".equals(reason)) return new McpSessionOperationResult(false, reason, "", "", "", "");
        return new McpSessionOperationResult("WAIT_CANCELLED".equals(reason), reason, operation, session, "", "");
    }

    /**
     * Handles the semantic snapshot operation.
     */
    public McpSessionSemanticSnapshot semanticSnapshot(String sessionId) {
        RegisteredMcpSession state = visibleSession(sessionId);
        if (state == null) {
            log.warn("MCP semantic snapshot requested for unknown sessionId={}", sessionId);
            return McpSessionSemanticSnapshot.unknown(Instant.now(clock));
        }
        return state.semanticSnapshot(Instant.now(clock));
    }

    /**
     * Coordinates the sleep briefly helper behavior for the surrounding workflow.
     */
    private void sleepBriefly() {
        try {
            Thread.sleep(50);
        } catch (InterruptedException exception) {
            Thread.currentThread()
                  .interrupt();
        }
    }

    /**
     * Waits for wait for state state and returns a bounded result.
     */
    public McpSessionOperationResult waitForState(String sessionId, String desiredState, int timeoutMillis) {
        String safeSessionId = normalize(sessionId);
        String expected = normalize(desiredState).toUpperCase(java.util.Locale.ROOT);
        long deadlineNanos = System.nanoTime() + java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(Math.max(0, timeoutMillis));
        while (System.nanoTime() < deadlineNanos) {
            RegisteredMcpSession state = visibleSession(safeSessionId);
            if (state == null) {
                return new McpSessionOperationResult(false, "SESSION_NOT_FOUND", "", safeSessionId, "", "");
            }
            if (state.connectionState()
                     .equals(expected)) {
                return new McpSessionOperationResult(true, "STATE_REACHED", operationId("wait", safeSessionId), safeSessionId, state.savedServerId(), state.connectionState());
            }
            sleepBriefly();
        }
        RegisteredMcpSession state = visibleSession(safeSessionId);
        return new McpSessionOperationResult(
                false,
                state == null ? "SESSION_NOT_FOUND" : "TIMEOUT",
                state == null ? "" : operationId("wait", safeSessionId),
                safeSessionId,
                state == null ? "" : state.savedServerId(),
                state == null ? "" : state.connectionState());
    }

    private String operationId(String action, String id) {
        return action + "-" + id + "-" + Instant.now(clock)
                                                .toEpochMilli();
    }

    /**
     * Selects the selected target.
     */
    public McpSessionOperationResult selected(String sessionId) {
        String safeSessionId = normalize(sessionId);
        RegisteredMcpSession state = visibleSession(safeSessionId);
        return new McpSessionOperationResult(
                state != null,
                state == null ? "SESSION_NOT_FOUND" : "SELECTED",
                operationId("select", safeSessionId),
                safeSessionId,
                state == null ? "" : state.savedServerId(),
                state == null ? "" : state.connectionState());
    }

    /**
     * Sends the send keys payload through the configured path.
     */
    public McpTerminalInputResult sendKeys(String sessionId, McpClientIdentity client, List<String> keyNames) {
        String safeSessionId = normalize(sessionId);
        String safeClientId = client == null ? "" : client.id();
        RegisteredMcpSession state = visibleSession(safeSessionId);
        if (state == null) {
            log.warn("MCP terminal keys rejected sessionId={} clientId={} reason=SESSION_NOT_FOUND", safeSessionId, safeClientId);
            return new McpTerminalInputResult(false, "SESSION_NOT_FOUND", safeSessionId, 0, 0);
        }
        BooleanSupplier permitted = controlGuard(safeSessionId, client);
        var denied = directInputDenial(state, permitted);
        if (denied != null) return denied;
        if (state.terminalInputTarget() == null) {
            log.warn("MCP terminal keys rejected sessionId={} clientId={} reason=TERMINAL_INPUT_UNAVAILABLE", safeSessionId, safeClientId);
            return new McpTerminalInputResult(false, "TERMINAL_INPUT_UNAVAILABLE", safeSessionId, 0, 0);
        }
        List<String> safeKeyNames = keyNames == null ? List.of() : List.copyOf(keyNames);
        boolean emitted = state.terminalInputTarget()
                               .sendMcpKeys(safeKeyNames, permitted);
        return new McpTerminalInputResult(emitted, emitted ? "SENT" : "UNSUPPORTED_KEY", safeSessionId, safeKeyNames.size(), 0);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<McpActiveSessionSummary> listActiveSessions() {
        Instant now = Instant.now(clock);
        return sessions.values()
                       .stream()
                       .filter(state -> visibleProfile(state) != null)
                       .sorted(Comparator.comparing(RegisteredMcpSession::sessionStartTimestamp))
                       .map(state -> state.toSummary(now))
                       .toList();
    }

    List<McpInternalLogEntry> visibleDiagnostics() {
        synchronized (controlLock) {
            return diagnosticEvents.stream()
                    .filter(event -> canSeeSession(event.sessionId()))
                    .map(event -> new McpInternalLogEntry(event.timestamp(), "INFO",
                            "SSH connection state " + event.state().name() + " sessionId=" + event.sessionId(), false))
                    .toList();
        }
    }

    private record SessionDiagnostic(String sessionId, Instant timestamp, SshConnectionState state) { }

    /**
     * Handles the connection diagnostics operation.
     */
    public McpSessionDiagnostics connectionDiagnostics(String sessionId) {
        McpSessionSemanticSnapshot snapshot = semanticSnapshot(sessionId);
        RegisteredMcpSession state = visibleSession(snapshot.sessionId());
        List<McpSessionDiagnostics.RouteStep> routeSteps = List.of();
        if (state != null && state.semanticStateSource() != null) {
            var appSnapshot = state.semanticStateSource().snapshot();
            if (visibleSession(sessionId) == state) {
                routeSteps = appSnapshot.recentConnectionSteps().reversed().stream()
                        .map(AppMcpSessionRegistry::routeStep).flatMap(java.util.Optional::stream).limit(12).toList();
            }
        }
        return new McpSessionDiagnostics(
                snapshot.sessionId(),
                snapshot.connectionState(),
                snapshot.shellState(),
                snapshot.currentDirectoryPath(),
                snapshot.semanticDiscrepancyCount(),
                snapshot.recentTerminalEventCount(),
                snapshot.recentLocalActivityCount(), routeSteps);
    }

    private static java.util.Optional<McpSessionDiagnostics.RouteStep> routeStep(cz.auderis.audatty.app.semantic.SessionConnectionStep step) {
        if (!step.source().equals("ssh-session") || !step.step().matches("ROUTE_[A-Z_]{1,16}_[1-5]")) {
            return java.util.Optional.empty();
        }
        String stage = step.step().substring(6, step.step().length() - 2);
        boolean validStage = java.util.Arrays.stream(cz.auderis.audatty.ssh.SshRouteException.Stage.values())
                .anyMatch(value -> value.name().equals(stage));
        String expectedStatus = stage.equals("CANCELLED") ? "CANCELLED" : "FAILED";
        if (!validStage || !step.status().equals(expectedStatus)) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new McpSessionDiagnostics.RouteStep(stage,
                step.step().charAt(step.step().length() - 1) - '0', expectedStatus, step.observedAt()));
    }

    /**
     * Handles the terminal health operation.
     */
    public McpTerminalHealth terminalHealth(String sessionId) {
        McpSessionSemanticSnapshot snapshot = semanticSnapshot(sessionId);
        return new McpTerminalHealth(
                snapshot.sessionId(),
                snapshot.terminalColumns(),
                snapshot.terminalRows(),
                snapshot.alternateScreen(),
                snapshot.bracketedPaste(),
                snapshot.focusReporting(),
                snapshot.mouseMode(),
                snapshot.parserPluginId(),
                snapshot.recentTerminalEventTypes());
    }
}
