package cz.auderis.audatty.app.semantic;

import cz.auderis.audatty.app.policy.SessionPolicyContext;
import cz.auderis.audatty.app.policy.SessionPolicyContextSource;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import cz.auderis.audatty.terminal.core.TerminalSemanticEventType;
import cz.auderis.audatty.terminal.core.TerminalSize;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Provides default session semantic model behavior for semantic session code.
 */

@Slf4j
public final class DefaultSessionSemanticModel implements SessionSemanticStateSource, SessionSemanticEventSink, SessionPolicyContextSource {

    private static final int DEFAULT_RECENT_EVENT_LIMIT = 100;

    private final Clock clock;
    private final int recentEventLimit;
    private final List<TerminalSemanticEvent> recentTerminalEvents;
    private final List<SessionConnectionStep> recentConnectionSteps;
    private final List<SessionHyperlinkRange> recentHyperlinkRanges;
    private final List<SessionCommandTranscriptEntry> recentCommandTranscript;
    private final List<SemanticObservation> recentHeuristicObservations;
    private final List<SessionLocalActivity> recentLocalActivities;
    private PendingHyperlink pendingHyperlink;
    private PendingCommand pendingCommand;
    private long commandSequence;
    private SessionIdentity identity;
    private SessionSemanticProvenance identityProvenance;
    private Instant sessionStartedAt;
    private Boolean selected;
    private Instant lastActivityAt;
    private SessionSemanticProvenance runtimeProvenance;
    private String connectionState;
    private SessionSemanticProvenance connectionStateProvenance;
    private long bytesReceived;
    private long bytesSent;
    private Instant lastReceivedAt;
    private Instant lastSentAt;
    private int reconnectCount;
    private SessionCurrentDirectory currentDirectory;
    private SessionShellState shellState;
    private SessionSemanticProvenance shellStateProvenance;
    private Integer lastExitStatus;
    private SessionSemanticProvenance lastExitStatusProvenance;
    private SessionTerminalFeatures terminalFeatures;
    private TerminalSize terminalSize;
    private SessionSemanticProvenance terminalSizeProvenance;
    private Boolean terminalFocused;
    private SessionSemanticProvenance terminalFocusProvenance;
    private Boolean alternateScreen;
    private SessionSemanticProvenance alternateScreenProvenance;
    private Boolean specialKeysSentToServer;
    private SessionSemanticProvenance specialKeyModeProvenance;
    private String parserPluginId;
    private SessionSemanticProvenance parserPluginProvenance;
    private SessionTerminalIdentity terminalIdentity;
    private SessionFeaturePolicyState featurePolicy;
    private SessionSemanticProvenance featurePolicyProvenance;
    private String remoteHost;
    private Instant updatedAt;

    public DefaultSessionSemanticModel() {
        this(Clock.systemUTC(), DEFAULT_RECENT_EVENT_LIMIT);
    }

    /**
     * Coordinates the default session semantic model helper behavior for the surrounding workflow.
     */
    public DefaultSessionSemanticModel(Clock clock, int recentEventLimit) {
        if (recentEventLimit < 1) {
            throw new IllegalArgumentException("Recent semantic event limit must be positive");
        }
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.recentEventLimit = recentEventLimit;
        this.recentTerminalEvents = new ArrayList<>();
        this.recentConnectionSteps = new ArrayList<>();
        this.recentHyperlinkRanges = new ArrayList<>();
        this.recentCommandTranscript = new ArrayList<>();
        this.recentHeuristicObservations = new ArrayList<>();
        this.recentLocalActivities = new ArrayList<>();
        this.shellState = SessionShellState.UNKNOWN;
        this.terminalFeatures = SessionTerminalFeatures.defaults();
        this.remoteHost = "";
        this.updatedAt = this.clock.instant();
        this.lastActivityAt = this.updatedAt;
    }

    /**
     * Updates the set remote host value.
     */
    public synchronized void setRemoteHost(String remoteHost) {
        this.remoteHost = remoteHost == null ? "" : remoteHost;
        touch(clock.instant());
    }

    private void touch(Instant now) {
        updatedAt = now;
        lastActivityAt = now;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized SessionSemanticSnapshot snapshot() {
        return new SessionSemanticSnapshot(
                Optional.ofNullable(identity),
                Optional.ofNullable(identityProvenance),
                Optional.ofNullable(sessionStartedAt),
                Optional.ofNullable(selected),
                Optional.ofNullable(lastActivityAt),
                Optional.ofNullable(runtimeProvenance),
                Optional.ofNullable(connectionState),
                Optional.ofNullable(connectionStateProvenance),
                new SessionConnectionHealth(
                        bytesReceived,
                        bytesSent,
                        Optional.ofNullable(lastReceivedAt),
                        Optional.ofNullable(lastSentAt),
                        reconnectCount),
                Optional.ofNullable(currentDirectory),
                shellState,
                Optional.ofNullable(shellStateProvenance),
                Optional.ofNullable(lastExitStatus),
                Optional.ofNullable(lastExitStatusProvenance),
                terminalFeatures,
                Optional.ofNullable(terminalSize),
                Optional.ofNullable(terminalSizeProvenance),
                Optional.ofNullable(terminalFocused),
                Optional.ofNullable(terminalFocusProvenance),
                Optional.ofNullable(alternateScreen),
                Optional.ofNullable(alternateScreenProvenance),
                Optional.ofNullable(specialKeysSentToServer),
                Optional.ofNullable(specialKeyModeProvenance),
                Optional.ofNullable(parserPluginId),
                Optional.ofNullable(parserPluginProvenance),
                Optional.ofNullable(terminalIdentity),
                Optional.ofNullable(featurePolicy),
                Optional.ofNullable(featurePolicyProvenance),
                updatedAt,
                discrepancies(),
                recentConnectionSteps,
                recentTerminalEvents,
                recentHyperlinkRanges,
                recentCommandTranscript,
                recentHeuristicObservations,
                recentLocalActivities);
    }

    /**
     * Coordinates the discrepancies helper behavior for the surrounding workflow.
     */
    private List<SessionSemanticDiscrepancy> discrepancies() {
        List<SessionSemanticDiscrepancy> discrepancies = new ArrayList<>();
        if (currentDirectory != null && currentDirectory.hostMismatch()) {
            discrepancies.add(new SessionSemanticDiscrepancy(
                    "CURRENT_DIRECTORY_HOST_MISMATCH",
                    "WARNING",
                    currentDirectory.provenance()
                                    .source(),
                    currentDirectory.provenance()
                                    .observedAt()));
        }
        if (shellStateProvenance != null && shellStateProvenance.confidence() == SemanticObservationConfidence.LOW) {
            discrepancies.add(new SessionSemanticDiscrepancy(
                    "LOW_CONFIDENCE_SHELL_STATE",
                    "INFO",
                    shellStateProvenance.source(),
                    shellStateProvenance.observedAt()));
        }
        if (lastExitStatusProvenance != null && lastExitStatusProvenance.confidence() == SemanticObservationConfidence.LOW) {
            discrepancies.add(new SessionSemanticDiscrepancy(
                    "LOW_CONFIDENCE_EXIT_STATUS",
                    "INFO",
                    lastExitStatusProvenance.source(),
                    lastExitStatusProvenance.observedAt()));
        }
        return List.copyOf(discrepancies);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized SessionPolicyContext policyContext() {
        return new SessionPolicyContext(
                Optional.ofNullable(identity)
                        .map(SessionIdentity::sessionId),
                Optional.ofNullable(identity)
                        .map(SessionIdentity::savedServerId),
                Optional.ofNullable(connectionState),
                shellState,
                Optional.ofNullable(selected),
                Optional.ofNullable(alternateScreen),
                Optional.ofNullable(specialKeysSentToServer),
                Optional.ofNullable(currentDirectory)
                        .map(SessionCurrentDirectory::hostMismatch)
                        .orElse(false),
                Optional.ofNullable(featurePolicy),
                recentLocalActivities.stream()
                                     .map(activity -> activity.type()
                                                              .name())
                                     .distinct()
                                     .toList(),
                recentHeuristicObservations.stream()
                                           .map(SemanticObservation::kind)
                                           .distinct()
                                           .toList());
    }

    /**
     * Handles the record identity operation.
     */
    public synchronized void recordIdentity(SessionIdentity identity) {
        if (identity == null) {
            return;
        }
        Instant now = clock.instant();
        this.identity = identity;
        this.identityProvenance = new SessionSemanticProvenance(
                "saved-profile",
                SemanticObservationConfidence.HIGH,
                now);
        touch(now);
    }

    /**
     * Records the record session started observation for diagnostics and semantic state.
     */
    public synchronized void recordSessionStarted(boolean selected) {
        Instant now = clock.instant();
        if (sessionStartedAt == null) {
            sessionStartedAt = now;
        }
        this.selected = selected;
        this.runtimeProvenance = new SessionSemanticProvenance(
                "app-session",
                SemanticObservationConfidence.HIGH,
                now);
        touch(now);
    }

    /**
     * Records the record selected observation for diagnostics and semantic state.
     */
    public synchronized void recordSelected(boolean selected) {
        Instant now = clock.instant();
        this.selected = selected;
        this.runtimeProvenance = new SessionSemanticProvenance(
                "app-session",
                SemanticObservationConfidence.HIGH,
                now);
        touch(now);
    }

    /**
     * Records the record connection state observation for diagnostics and semantic state.
     */
    public synchronized void recordConnectionState(String connectionState) {
        if (connectionState == null || connectionState.isBlank()) {
            return;
        }
        Instant now = clock.instant();
        this.connectionState = connectionState;
        this.connectionStateProvenance = new SessionSemanticProvenance(
                "ssh-session",
                SemanticObservationConfidence.HIGH,
                now);
        touch(now);
        log.debug("Session semantic connection state recorded state={}", connectionState);
    }

    /**
     * Records the record connection step observation for diagnostics and semantic state.
     */
    public synchronized void recordConnectionStep(String step, String status, String source, String detail) {
        if (step == null || step.isBlank()) {
            return;
        }
        Instant now = clock.instant();
        recentConnectionSteps.add(new SessionConnectionStep(step, status, source, detail, now));
        while (recentConnectionSteps.size() > recentEventLimit) {
            recentConnectionSteps.removeFirst();
        }
        touch(now);
        log.info("Session semantic connection step recorded step={} status={} source={}", step, status, source);
    }

    /**
     * Records the record bytes received observation for diagnostics and semantic state.
     */
    public synchronized void recordBytesReceived(int byteCount) {
        if (byteCount <= 0) {
            return;
        }
        Instant now = clock.instant();
        bytesReceived += byteCount;
        lastReceivedAt = now;
        touch(now);
    }

    /**
     * Records the record bytes sent observation for diagnostics and semantic state.
     */
    public synchronized void recordBytesSent(int byteCount) {
        if (byteCount <= 0) {
            return;
        }
        Instant now = clock.instant();
        bytesSent += byteCount;
        lastSentAt = now;
        touch(now);
    }

    /**
     * Records the record terminal input observation for diagnostics and semantic state.
     */
    public synchronized void recordTerminalInput(int byteCount) {
        if (byteCount <= 0 || shellState != SessionShellState.PROMPT_IDLE) {
            return;
        }
        Instant now = clock.instant();
        shellState = SessionShellState.COMMAND_EDITING;
        shellStateProvenance = new SessionSemanticProvenance(
                "terminal-input",
                SemanticObservationConfidence.MEDIUM,
                now);
        touch(now);
        log.debug("Session semantic shell state changed state={}", shellState);
    }

    /**
     * Records the record reconnect requested observation for diagnostics and semantic state.
     */
    public synchronized void recordReconnectRequested() {
        reconnectCount++;
        touch(clock.instant());
        log.info("Session semantic reconnect requested reconnectCount={}", reconnectCount);
    }

    /**
     * Records the record terminal size observation for diagnostics and semantic state.
     */
    public synchronized void recordTerminalSize(TerminalSize terminalSize) {
        if (terminalSize == null) {
            return;
        }
        Instant now = clock.instant();
        this.terminalSize = terminalSize;
        this.terminalSizeProvenance = new SessionSemanticProvenance(
                "terminal-panel",
                SemanticObservationConfidence.HIGH,
                now);
        touch(now);
        log.debug("Session semantic terminal size recorded size={}", terminalSize);
    }

    /**
     * Records the record terminal focus observation for diagnostics and semantic state.
     */
    public synchronized void recordTerminalFocus(boolean focused) {
        Instant now = clock.instant();
        terminalFocused = focused;
        terminalFocusProvenance = new SessionSemanticProvenance(
                "terminal-panel",
                SemanticObservationConfidence.HIGH,
                now);
        touch(now);
    }

    /**
     * Records the record alternate screen observation for diagnostics and semantic state.
     */
    public synchronized void recordAlternateScreen(boolean alternateScreen) {
        Instant now = clock.instant();
        this.alternateScreen = alternateScreen;
        this.alternateScreenProvenance = new SessionSemanticProvenance(
                "terminal-panel",
                SemanticObservationConfidence.HIGH,
                now);
        touch(now);
        log.debug("Session semantic alternate-screen state recorded alternateScreen={}", alternateScreen);
    }

    /**
     * Records the record special key mode observation for diagnostics and semantic state.
     */
    public synchronized void recordSpecialKeyMode(boolean specialKeysSentToServer) {
        Instant now = clock.instant();
        this.specialKeysSentToServer = specialKeysSentToServer;
        this.specialKeyModeProvenance = new SessionSemanticProvenance(
                "terminal-panel",
                SemanticObservationConfidence.HIGH,
                now);
        touch(now);
        log.info("Session semantic special-key mode recorded sentToServer={}", specialKeysSentToServer);
    }

    /**
     * Records the record parser plugin observation for diagnostics and semantic state.
     */
    public synchronized void recordParserPlugin(String parserPluginId) {
        if (parserPluginId == null || parserPluginId.isBlank()) {
            return;
        }
        Instant now = clock.instant();
        this.parserPluginId = parserPluginId;
        this.parserPluginProvenance = new SessionSemanticProvenance(
                "saved-profile",
                SemanticObservationConfidence.HIGH,
                now);
        touch(now);
        log.info("Session semantic parser plugin recorded parserPluginId={}", parserPluginId);
    }

    /**
     * Records the record terminal identity observation for diagnostics and semantic state.
     */
    public synchronized void recordTerminalIdentity(String term, List<String> environmentVariableNames) {
        if (term == null || term.isBlank()) {
            return;
        }
        Instant now = clock.instant();
        this.terminalIdentity = new SessionTerminalIdentity(
                term,
                environmentVariableNames,
                new SessionSemanticProvenance(
                        "ssh-terminal-identity",
                        SemanticObservationConfidence.HIGH,
                        now));
        touch(now);
        log.info("Session semantic terminal identity recorded term={} environmentVariableCount={}",
                term,
                environmentVariableNames == null ? 0 : environmentVariableNames.size());
    }

    /**
     * Records the record feature policy observation for diagnostics and semantic state.
     */
    public synchronized void recordFeaturePolicy(SessionFeaturePolicyState featurePolicy) {
        if (featurePolicy == null) {
            return;
        }
        Instant now = clock.instant();
        this.featurePolicy = featurePolicy;
        this.featurePolicyProvenance = new SessionSemanticProvenance(
                "saved-profile",
                SemanticObservationConfidence.HIGH,
                now);
        touch(now);
        log.info("Session semantic feature policy recorded pastePolicy={}", featurePolicy.pastePolicy());
    }

    /**
     * Records the record local activity observation for diagnostics and semantic state.
     */
    public synchronized void recordLocalActivity(SessionLocalActivityType type, String source, java.util.Map<String, String> attributes) {
        Instant now = clock.instant();
        recentLocalActivities.add(new SessionLocalActivity(type, source, now, attributes));
        while (recentLocalActivities.size() > recentEventLimit) {
            recentLocalActivities.removeFirst();
        }
        touch(now);
        log.debug("Session semantic local activity recorded type={} source={}", type, source);
    }

    /**
     * Records the record heuristic observations observation for diagnostics and semantic state.
     */
    public synchronized void recordHeuristicObservations(List<SemanticObservation> observations) {
        if (observations == null || observations.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        observations.stream()
                    .filter(observation -> observation != null)
                    .forEach(recentHeuristicObservations::add);
        while (recentHeuristicObservations.size() > recentEventLimit) {
            recentHeuristicObservations.removeFirst();
        }
        touch(now);
        log.debug("Session semantic heuristic observations recorded count={}", observations.size());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public synchronized void acceptTerminalEvent(TerminalSemanticEvent event) {
        if (event == null) {
            return;
        }
        Instant now = clock.instant();
        addRecentEvent(event);
        if (event.type() == TerminalSemanticEventType.CURRENT_DIRECTORY) {
            String announcedHost = event.attributes()
                                        .getOrDefault("host", "");
            currentDirectory = new SessionCurrentDirectory(
                    event.attributes()
                         .getOrDefault("uri", ""),
                    announcedHost,
                    event.attributes()
                         .getOrDefault("path", ""),
                    remoteHost,
                    hostMismatch(announcedHost, remoteHost),
                    now,
                    new SessionSemanticProvenance("OSC7", SemanticObservationConfidence.MEDIUM, now));
        } else if (event.type() == TerminalSemanticEventType.SHELL_INTEGRATION_MARKER) {
            applyShellMarker(event, now);
        } else if (event.type() == TerminalSemanticEventType.TERMINAL_MODE_CHANGED) {
            terminalFeatures = terminalFeatures.withMode(
                    event.attributes()
                         .getOrDefault("mode", ""),
                    Boolean.parseBoolean(event.attributes()
                                              .getOrDefault("enabled", "false")));
        } else if (event.type() == TerminalSemanticEventType.CURSOR_SHAPE_CHANGED) {
            terminalFeatures = terminalFeatures.withCursorShape(event.attributes()
                                                                     .getOrDefault("shape", "DEFAULT"));
        } else if (event.type() == TerminalSemanticEventType.HYPERLINK) {
            applyHyperlink(event, now);
        }
        touch(now);
    }

    private void addRecentEvent(TerminalSemanticEvent event) {
        recentTerminalEvents.add(event);
        while (recentTerminalEvents.size() > recentEventLimit) {
            recentTerminalEvents.removeFirst();
        }
    }

    public synchronized void resetShellObservations() {
        currentDirectory = null;
        pendingCommand = null;
        shellState = SessionShellState.UNKNOWN;
        shellStateProvenance = null;
        lastExitStatus = null;
        lastExitStatusProvenance = null;
    }

    private boolean hostMismatch(String announcedHost, String expectedHost) {
        return !announcedHost.isBlank()
                && !expectedHost.isBlank()
                && !announcedHost.equalsIgnoreCase(expectedHost);
    }

    /**
     * Applies the apply shell marker operation to the current state.
     */
    private void applyShellMarker(TerminalSemanticEvent event, Instant now) {
        String marker = event.attributes()
                             .getOrDefault("marker", "");
        if ("A".equals(marker)) {
            SemanticObservationConfidence confidence = promptStartConfidence();
            shellState = SessionShellState.PROMPT_RENDERING;
            shellStateProvenance = osc133Provenance(now, confidence);
        } else if ("B".equals(marker)) {
            SemanticObservationConfidence confidence = promptEndConfidence();
            shellState = SessionShellState.PROMPT_IDLE;
            shellStateProvenance = osc133Provenance(now, confidence);
        } else if ("C".equals(marker)) {
            SemanticObservationConfidence confidence = commandStartConfidence();
            startCommand(now, confidence);
            shellState = SessionShellState.COMMAND_RUNNING;
            shellStateProvenance = osc133Provenance(now, confidence);
            lastExitStatus = null;
            lastExitStatusProvenance = null;
        } else if ("D".equals(marker)) {
            SemanticObservationConfidence confidence = commandFinishedConfidence();
            Integer parsedExitStatus = parseExitStatus(event.attributes()
                                                            .get("parameters"));
            finishCommand(now, parsedExitStatus, confidence);
            shellState = SessionShellState.COMMAND_FINISHED;
            shellStateProvenance = osc133Provenance(now, confidence);
            lastExitStatus = parsedExitStatus;
            lastExitStatusProvenance = lastExitStatus == null ? null : osc133Provenance(now, confidence);
        } else {
            shellState = SessionShellState.UNKNOWN;
            shellStateProvenance = osc133Provenance(now, SemanticObservationConfidence.LOW);
            lastExitStatus = null;
            lastExitStatusProvenance = null;
        }
    }

    /**
     * Applies the apply hyperlink operation to the current state.
     */
    private void applyHyperlink(TerminalSemanticEvent event, Instant now) {
        boolean active = Boolean.parseBoolean(event.attributes()
                                                   .getOrDefault("active", "false"));
        if (active) {
            pendingHyperlink = new PendingHyperlink(
                    event.attributes()
                         .getOrDefault("uri", ""),
                    event.attributes()
                         .getOrDefault("id", ""),
                    parsePosition(event.attributes()
                                       .get("column")),
                    parsePosition(event.attributes()
                                       .get("row")));
            return;
        }
        if (pendingHyperlink == null) {
            return;
        }
        SessionSemanticProvenance provenance = new SessionSemanticProvenance(
                "OSC8",
                SemanticObservationConfidence.MEDIUM,
                now);
        recentHyperlinkRanges.add(new SessionHyperlinkRange(
                pendingHyperlink.uri(),
                pendingHyperlink.id(),
                pendingHyperlink.startColumn(),
                pendingHyperlink.startRow(),
                parsePosition(event.attributes()
                                   .get("column")),
                parsePosition(event.attributes()
                                   .get("row")),
                now,
                provenance));
        while (recentHyperlinkRanges.size() > recentEventLimit) {
            recentHyperlinkRanges.removeFirst();
        }
        pendingHyperlink = null;
    }

    private SemanticObservationConfidence promptStartConfidence() {
        return shellState == SessionShellState.COMMAND_RUNNING
                ? SemanticObservationConfidence.LOW
                : SemanticObservationConfidence.MEDIUM;
    }

    private SessionSemanticProvenance osc133Provenance(Instant now, SemanticObservationConfidence confidence) {
        return new SessionSemanticProvenance("OSC133", confidence, now);
    }

    private SemanticObservationConfidence promptEndConfidence() {
        return shellState == SessionShellState.PROMPT_RENDERING
                ? SemanticObservationConfidence.MEDIUM
                : SemanticObservationConfidence.LOW;
    }

    /**
     * Coordinates the command start confidence helper behavior for the surrounding workflow.
     */
    private SemanticObservationConfidence commandStartConfidence() {
        return shellState == SessionShellState.COMMAND_EDITING
                || shellState == SessionShellState.PROMPT_IDLE
                || shellState == SessionShellState.UNKNOWN
                ? SemanticObservationConfidence.MEDIUM
                : SemanticObservationConfidence.LOW;
    }

    /**
     * Coordinates the start command helper behavior for the surrounding workflow.
     */
    private void startCommand(Instant now, SemanticObservationConfidence confidence) {
        if (pendingCommand != null) {
            addCommandTranscript(pendingCommand.toEntry(
                    now,
                    null,
                    bytesReceived,
                    false,
                    osc133Provenance(now, SemanticObservationConfidence.LOW)));
        }
        pendingCommand = new PendingCommand(
                ++commandSequence,
                remoteHost,
                currentDirectory == null ? "" : currentDirectory.path(),
                now,
                bytesReceived,
                osc133Provenance(now, confidence));
    }

    private SemanticObservationConfidence commandFinishedConfidence() {
        return shellState == SessionShellState.COMMAND_RUNNING
                ? SemanticObservationConfidence.MEDIUM
                : SemanticObservationConfidence.LOW;
    }

    /**
     * Parses the parse exit status value from user or protocol input.
     */
    private Integer parseExitStatus(String parameters) {
        if (parameters == null || parameters.isBlank()) {
            return null;
        }
        String firstParameter = parameters.split(";", 2)[0];
        try {
            return Integer.parseInt(firstParameter);
        } catch (NumberFormatException exception) {
            log.debug("Ignoring invalid command exit status");
            return null;
        }
    }

    /**
     * Coordinates the finish command helper behavior for the surrounding workflow.
     */
    private void finishCommand(Instant now, Integer exitStatus, SemanticObservationConfidence confidence) {
        if (pendingCommand == null) {
            addCommandTranscript(new SessionCommandTranscriptEntry(
                    ++commandSequence,
                    remoteHost,
                    currentDirectory == null ? "" : currentDirectory.path(),
                    now,
                    now,
                    exitStatus,
                    bytesReceived,
                    bytesReceived,
                    false,
                    osc133Provenance(now, SemanticObservationConfidence.LOW)));
            return;
        }
        addCommandTranscript(pendingCommand.toEntry(
                now,
                exitStatus,
                bytesReceived,
                true,
                osc133Provenance(now, confidence)));
        pendingCommand = null;
    }

    /**
     * Parses the parse position value from user or protocol input.
     */
    private int parsePosition(String value) {
        if (value == null || value.isBlank()) {
            return -1;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            log.trace("Ignoring invalid semantic terminal position value={}", value, exception);
            return -1;
        }
    }

    /**
     * Coordinates the add command transcript helper behavior for the surrounding workflow.
     */
    private void addCommandTranscript(SessionCommandTranscriptEntry entry) {
        recentCommandTranscript.add(entry);
        while (recentCommandTranscript.size() > recentEventLimit) {
            recentCommandTranscript.removeFirst();
        }
    }

    /**
     * Carries pending hyperlink data across semantic session boundaries.
     */
    private record PendingHyperlink(String uri, String id, int startColumn, int startRow) {
    }

    /**
     * Carries pending command data across semantic session boundaries.
     */
    private record PendingCommand(
            long sequence,
            String remoteHost,
            String currentDirectory,
            Instant startedAt,
            long outputStartBytes,
            SessionSemanticProvenance provenance) {

        private SessionCommandTranscriptEntry toEntry(
                Instant finishedAt,
                Integer exitStatus,
                long outputEndBytes,
                boolean complete,
                SessionSemanticProvenance finishProvenance
        ) {
            return new SessionCommandTranscriptEntry(
                    sequence,
                    remoteHost,
                    currentDirectory,
                    startedAt,
                    finishedAt,
                    exitStatus,
                    outputStartBytes,
                    outputEndBytes,
                    complete,
                    finishProvenance == null ? provenance : finishProvenance);
        }
    }

}
