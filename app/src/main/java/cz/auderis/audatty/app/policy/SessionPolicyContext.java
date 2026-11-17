package cz.auderis.audatty.app.policy;

import cz.auderis.audatty.app.semantic.SessionFeaturePolicyState;
import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.app.semantic.SessionSemanticSnapshot;
import cz.auderis.audatty.app.semantic.SemanticObservation;
import cz.auderis.audatty.app.semantic.SessionShellState;

import java.util.List;
import java.util.Optional;

/**
 * Carries session policy context data across terminal policy boundaries.
 */

public record SessionPolicyContext(
        Optional<String> sessionId,
        Optional<String> savedServerId,
        Optional<String> connectionState,
        SessionShellState shellState,
        Optional<Boolean> selected,
        Optional<Boolean> alternateScreen,
        Optional<Boolean> specialKeysSentToServer,
        boolean currentDirectoryHostMismatch,
        Optional<SessionFeaturePolicyState> featurePolicy,
        List<String> recentLocalActivityTypes,
        List<String> recentHeuristicObservationKinds) {

    public SessionPolicyContext {
        sessionId = normalizeOptional(sessionId);
        savedServerId = normalizeOptional(savedServerId);
        connectionState = normalizeOptional(connectionState);
        if (shellState == null) {
            shellState = SessionShellState.UNKNOWN;
        }
        selected = selected == null ? Optional.empty() : selected;
        alternateScreen = alternateScreen == null ? Optional.empty() : alternateScreen;
        specialKeysSentToServer = specialKeysSentToServer == null ? Optional.empty() : specialKeysSentToServer;
        featurePolicy = featurePolicy == null ? Optional.empty() : featurePolicy;
        recentLocalActivityTypes = recentLocalActivityTypes == null ? List.of() : List.copyOf(recentLocalActivityTypes);
        recentHeuristicObservationKinds = recentHeuristicObservationKinds == null ? List.of() : List.copyOf(recentHeuristicObservationKinds);
    }

    /** Projects one coherent semantic snapshot into redacted policy context. */
    public static SessionPolicyContext from(SessionSemanticSnapshot snapshot) {
        return new SessionPolicyContext(
                snapshot.identity().map(SessionIdentity::sessionId),
                snapshot.identity().map(SessionIdentity::savedServerId),
                snapshot.connectionState(), snapshot.shellState(), snapshot.selected(),
                snapshot.alternateScreen(), snapshot.specialKeysSentToServer(),
                snapshot.currentDirectory().map(SessionCurrentDirectory::hostMismatch).orElse(false),
                snapshot.featurePolicy(),
                snapshot.recentLocalActivities().stream().map(activity -> activity.type().name()).distinct().toList(),
                snapshot.recentHeuristicObservations().stream().map(SemanticObservation::kind).distinct().toList());
    }

    /**
     * Coordinates the normalize optional helper behavior for the surrounding workflow.
     */
    private static Optional<String> normalizeOptional(Optional<String> value) {
        if (value == null || value.isEmpty() || value.get()
                                                     .isBlank()) {
            return Optional.empty();
        }
        return Optional.of(value.get());
    }

    /**
     * Handles the unknown operation.
     */
    public static SessionPolicyContext unknown() {
        return new SessionPolicyContext(
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                SessionShellState.UNKNOWN,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                false,
                Optional.empty(),
                List.of(),
                List.of());
    }

}
