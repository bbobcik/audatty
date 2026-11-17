package cz.auderis.audatty.app.semantic;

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
public final class DefaultSessionSemanticModel implements SessionSemanticStateSource, SessionSemanticEventSink {

    private static final int DEFAULT_RECENT_EVENT_LIMIT = 100;

    private final Clock clock;
    private final int recentEventLimit;
    private final List<TerminalSemanticEvent> recentTerminalEvents;
    private final List<SessionConnectionStep> recentConnectionSteps;
    private final SessionHyperlinkObservations hyperlinks;
    private final ShellSemanticObservations shell;
    private final List<SemanticObservation> recentHeuristicObservations;
    private final List<SessionLocalActivity> recentLocalActivities;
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
        this.hyperlinks = new SessionHyperlinkObservations(recentEventLimit, log);
        this.shell = new ShellSemanticObservations(recentEventLimit, log);
        this.recentHeuristicObservations = new ArrayList<>();
        this.recentLocalActivities = new ArrayList<>();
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
                shell.state(),
                Optional.ofNullable(shell.stateProvenance()),
                Optional.ofNullable(shell.lastExitStatus()),
                Optional.ofNullable(shell.lastExitStatusProvenance()),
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
                hyperlinks.ranges(),
                shell.transcript(),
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
        var shellStateProvenance = shell.stateProvenance();
        if (shellStateProvenance != null && shellStateProvenance.confidence() == SemanticObservationConfidence.LOW) {
            discrepancies.add(new SessionSemanticDiscrepancy(
                    "LOW_CONFIDENCE_SHELL_STATE",
                    "INFO",
                    shellStateProvenance.source(),
                    shellStateProvenance.observedAt()));
        }
        var lastExitStatusProvenance = shell.lastExitStatusProvenance();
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
        if (byteCount <= 0 || shell.state() != SessionShellState.PROMPT_IDLE) {
            return;
        }
        Instant now = clock.instant();
        shell.recordInput(now);
        touch(now);
        log.debug("Session semantic shell state changed state={}", shell.state());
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
            shell.observe(event, now, remoteHost, currentDirectory == null ? "" : currentDirectory.path(), bytesReceived);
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
            hyperlinks.observe(event, now);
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
        shell.reset();
    }

    private boolean hostMismatch(String announcedHost, String expectedHost) {
        return !announcedHost.isBlank()
                && !expectedHost.isBlank()
                && !announcedHost.equalsIgnoreCase(expectedHost);
    }
}
