package cz.auderis.audatty.app.semantic;

import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import cz.auderis.audatty.terminal.core.TerminalSize;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Carries session semantic snapshot data across semantic session boundaries.
 */

public record SessionSemanticSnapshot(
        Optional<SessionIdentity> identity,
        Optional<SessionSemanticProvenance> identityProvenance,
        Optional<Instant> sessionStartedAt,
        Optional<Boolean> selected,
        Optional<Instant> lastActivityAt,
        Optional<SessionSemanticProvenance> runtimeProvenance,
        Optional<String> connectionState,
        Optional<SessionSemanticProvenance> connectionStateProvenance,
        SessionConnectionHealth connectionHealth,
        Optional<SessionCurrentDirectory> currentDirectory,
        SessionShellState shellState,
        Optional<SessionSemanticProvenance> shellStateProvenance,
        Optional<Integer> lastExitStatus,
        Optional<SessionSemanticProvenance> lastExitStatusProvenance,
        SessionTerminalFeatures terminalFeatures,
        Optional<TerminalSize> terminalSize,
        Optional<SessionSemanticProvenance> terminalSizeProvenance,
        Optional<Boolean> terminalFocused,
        Optional<SessionSemanticProvenance> terminalFocusProvenance,
        Optional<Boolean> alternateScreen,
        Optional<SessionSemanticProvenance> alternateScreenProvenance,
        Optional<Boolean> specialKeysSentToServer,
        Optional<SessionSemanticProvenance> specialKeyModeProvenance,
        Optional<String> parserPluginId,
        Optional<SessionSemanticProvenance> parserPluginProvenance,
        Optional<SessionTerminalIdentity> terminalIdentity,
        Optional<SessionFeaturePolicyState> featurePolicy,
        Optional<SessionSemanticProvenance> featurePolicyProvenance,
        Instant updatedAt,
        List<SessionSemanticDiscrepancy> discrepancies,
        List<SessionConnectionStep> recentConnectionSteps,
        List<TerminalSemanticEvent> recentTerminalEvents,
        List<SessionHyperlinkRange> recentHyperlinkRanges,
        List<SessionCommandTranscriptEntry> recentCommandTranscript,
        List<SemanticObservation> recentHeuristicObservations,
        List<SessionLocalActivity> recentLocalActivities) {

    public SessionSemanticSnapshot {
        identity = identity == null ? Optional.empty() : identity;
        identityProvenance = identityProvenance == null ? Optional.empty() : identityProvenance;
        sessionStartedAt = sessionStartedAt == null ? Optional.empty() : sessionStartedAt;
        selected = selected == null ? Optional.empty() : selected;
        lastActivityAt = lastActivityAt == null ? Optional.empty() : lastActivityAt;
        runtimeProvenance = runtimeProvenance == null ? Optional.empty() : runtimeProvenance;
        connectionState = connectionState == null ? Optional.empty() : connectionState;
        connectionStateProvenance = connectionStateProvenance == null ? Optional.empty() : connectionStateProvenance;
        connectionHealth = connectionHealth == null ? SessionConnectionHealth.empty() : connectionHealth;
        currentDirectory = currentDirectory == null ? Optional.empty() : currentDirectory;
        if (shellState == null) {
            throw new IllegalArgumentException("Shell state must be specified");
        }
        shellStateProvenance = shellStateProvenance == null ? Optional.empty() : shellStateProvenance;
        lastExitStatus = lastExitStatus == null ? Optional.empty() : lastExitStatus;
        lastExitStatusProvenance = lastExitStatusProvenance == null ? Optional.empty() : lastExitStatusProvenance;
        terminalFeatures = terminalFeatures == null ? SessionTerminalFeatures.defaults() : terminalFeatures;
        terminalSize = terminalSize == null ? Optional.empty() : terminalSize;
        terminalSizeProvenance = terminalSizeProvenance == null ? Optional.empty() : terminalSizeProvenance;
        terminalFocused = terminalFocused == null ? Optional.empty() : terminalFocused;
        terminalFocusProvenance = terminalFocusProvenance == null ? Optional.empty() : terminalFocusProvenance;
        alternateScreen = alternateScreen == null ? Optional.empty() : alternateScreen;
        alternateScreenProvenance = alternateScreenProvenance == null ? Optional.empty() : alternateScreenProvenance;
        specialKeysSentToServer = specialKeysSentToServer == null ? Optional.empty() : specialKeysSentToServer;
        specialKeyModeProvenance = specialKeyModeProvenance == null ? Optional.empty() : specialKeyModeProvenance;
        parserPluginId = parserPluginId == null ? Optional.empty() : parserPluginId;
        parserPluginProvenance = parserPluginProvenance == null ? Optional.empty() : parserPluginProvenance;
        terminalIdentity = terminalIdentity == null ? Optional.empty() : terminalIdentity;
        featurePolicy = featurePolicy == null ? Optional.empty() : featurePolicy;
        featurePolicyProvenance = featurePolicyProvenance == null ? Optional.empty() : featurePolicyProvenance;
        if (updatedAt == null) {
            throw new IllegalArgumentException("Update time must be specified");
        }
        discrepancies = discrepancies == null ? List.of() : List.copyOf(discrepancies);
        recentConnectionSteps = recentConnectionSteps == null ? List.of() : List.copyOf(recentConnectionSteps);
        recentTerminalEvents = recentTerminalEvents == null ? List.of() : List.copyOf(recentTerminalEvents);
        recentHyperlinkRanges = recentHyperlinkRanges == null ? List.of() : List.copyOf(recentHyperlinkRanges);
        recentCommandTranscript = recentCommandTranscript == null ? List.of() : List.copyOf(recentCommandTranscript);
        recentHeuristicObservations = recentHeuristicObservations == null ? List.of() : List.copyOf(recentHeuristicObservations);
        recentLocalActivities = recentLocalActivities == null ? List.of() : List.copyOf(recentLocalActivities);
    }

    /**
     * Handles the empty operation.
     */
    public static SessionSemanticSnapshot empty(Instant updatedAt) {
        return new SessionSemanticSnapshot(
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                SessionConnectionHealth.empty(),
                Optional.empty(),
                SessionShellState.UNKNOWN,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                SessionTerminalFeatures.defaults(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                updatedAt,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of());
    }

}
