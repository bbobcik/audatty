package cz.auderis.audatty.app;

import com.google.inject.Singleton;
import cz.auderis.audatty.app.semantic.SessionSemanticProvenance;
import cz.auderis.audatty.app.semantic.SessionSemanticSnapshot;
import cz.auderis.audatty.app.semantic.SessionSemanticStateSource;
import cz.auderis.audatty.mcp.api.McpActiveSessionSource;
import cz.auderis.audatty.mcp.api.McpActiveSessionSummary;
import cz.auderis.audatty.mcp.api.McpSessionSemanticSnapshot;
import cz.auderis.audatty.ssh.SshConnectionState;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Singleton
public final class AppMcpSessionRegistry implements McpActiveSessionSource {

    private final Map<String, SessionState> sessions = new ConcurrentHashMap<>();
    private final Clock clock;

    public AppMcpSessionRegistry() {
        this(Clock.systemUTC());
    }

    AppMcpSessionRegistry(Clock clock) {
        this.clock = clock;
    }

    public void register(
            String sessionId,
            String savedServerId,
            String title,
            String remoteHost,
            int remotePort,
            String username,
            boolean mcpAccessEnabled
    ) {
        if (!mcpAccessEnabled) {
            sessions.remove(sessionId);
            return;
        }
        sessions.put(sessionId, new SessionState(
                sessionId,
                savedServerId,
                title,
                remoteHost,
                remotePort,
                username,
                Instant.now(clock),
                SshConnectionState.DISCONNECTED.name(),
                false,
                false,
                false,
                null));
    }

    public void updateStatus(
            String sessionId,
            SshConnectionState connectionState,
            boolean alternateScreen,
            boolean specialKeyMode
    ) {
        sessions.computeIfPresent(sessionId, (ignored, state) -> state.withStatus(connectionState.name(), alternateScreen, specialKeyMode));
    }

    public void select(String sessionId) {
        sessions.replaceAll((ignored, state) -> state.withSelected(state.sessionId().equals(sessionId)));
    }

    public void updateSemanticStateSource(String sessionId, SessionSemanticStateSource semanticStateSource) {
        sessions.computeIfPresent(sessionId, (ignored, state) -> state.withSemanticStateSource(semanticStateSource));
    }

    public void remove(String sessionId) {
        sessions.remove(sessionId);
    }

    @Override
    public List<McpActiveSessionSummary> listActiveSessions() {
        Instant now = Instant.now(clock);
        return sessions.values().stream()
                .sorted(Comparator.comparing(SessionState::sessionStartTimestamp))
                .map(state -> state.toSummary(now))
                .toList();
    }

    private record SessionState(
            String sessionId,
            String savedServerId,
            String title,
            String remoteHost,
            int remotePort,
            String username,
            Instant sessionStartTimestamp,
            String connectionState,
            boolean selected,
            boolean alternateScreen,
            boolean specialKeyMode,
            SessionSemanticStateSource semanticStateSource
    ) {

        SessionState withStatus(String state, boolean alternate, boolean specialKeys) {
            return new SessionState(
                    sessionId,
                    savedServerId,
                    title,
                    remoteHost,
                    remotePort,
                    username,
                    sessionStartTimestamp,
                    state,
                    selected,
                    alternate,
                    specialKeys,
                    semanticStateSource);
        }

        SessionState withSelected(boolean selected) {
            return new SessionState(
                    sessionId,
                    savedServerId,
                    title,
                    remoteHost,
                    remotePort,
                    username,
                    sessionStartTimestamp,
                    connectionState,
                    selected,
                    alternateScreen,
                    specialKeyMode,
                    semanticStateSource);
        }

        SessionState withSemanticStateSource(SessionSemanticStateSource semanticStateSource) {
            return new SessionState(
                    sessionId,
                    savedServerId,
                    title,
                    remoteHost,
                    remotePort,
                    username,
                    sessionStartTimestamp,
                    connectionState,
                    selected,
                    alternateScreen,
                    specialKeyMode,
                    semanticStateSource);
        }

        McpActiveSessionSummary toSummary(Instant now) {
            return new McpActiveSessionSummary(
                    sessionId,
                    savedServerId,
                    title,
                    connectionState,
                    Duration.between(sessionStartTimestamp, now).toMillis(),
                    sessionStartTimestamp,
                    selected,
                    alternateScreen,
                    specialKeyMode,
                    remoteHost,
                    remotePort,
                    username,
                    semanticSnapshot(now));
        }

        private McpSessionSemanticSnapshot semanticSnapshot(Instant now) {
            if (semanticStateSource == null) {
                return McpSessionSemanticSnapshot.unknown(now);
            }
            SessionSemanticSnapshot snapshot = semanticStateSource.snapshot();
            return new McpSessionSemanticSnapshot(
                    snapshot.identity().map(identity -> identity.sessionId()).orElse(""),
                    snapshot.identity().map(identity -> identity.savedServerId()).orElse(""),
                    snapshot.identity().map(identity -> identity.title()).orElse(""),
                    snapshot.identity().map(identity -> identity.remoteHost()).orElse(""),
                    snapshot.identity().map(identity -> identity.remotePort()).orElse(0),
                    snapshot.identity().map(identity -> identity.username()).orElse(""),
                    snapshot.identityProvenance().map(SessionSemanticProvenance::source).orElse(""),
                    snapshot.identityProvenance().map(provenance -> provenance.confidence().name()).orElse(""),
                    snapshot.identityProvenance().map(SessionSemanticProvenance::observedAt).orElse(null),
                    snapshot.sessionStartedAt().orElse(null),
                    snapshot.selected().orElse(null),
                    snapshot.lastActivityAt().orElse(null),
                    snapshot.runtimeProvenance().map(SessionSemanticProvenance::source).orElse(""),
                    snapshot.runtimeProvenance().map(provenance -> provenance.confidence().name()).orElse(""),
                    snapshot.runtimeProvenance().map(SessionSemanticProvenance::observedAt).orElse(null),
                    snapshot.connectionState().orElse(""),
                    snapshot.connectionStateProvenance().map(SessionSemanticProvenance::source).orElse(""),
                    snapshot.connectionStateProvenance().map(provenance -> provenance.confidence().name()).orElse(""),
                    snapshot.connectionStateProvenance().map(SessionSemanticProvenance::observedAt).orElse(null),
                    snapshot.shellState().name(),
                    snapshot.shellStateProvenance().map(SessionSemanticProvenance::source).orElse(""),
                    snapshot.shellStateProvenance().map(provenance -> provenance.confidence().name()).orElse(""),
                    snapshot.shellStateProvenance().map(SessionSemanticProvenance::observedAt).orElse(null),
                    snapshot.lastExitStatus().orElse(null),
                    snapshot.lastExitStatusProvenance().map(SessionSemanticProvenance::source).orElse(""),
                    snapshot.lastExitStatusProvenance().map(provenance -> provenance.confidence().name()).orElse(""),
                    snapshot.lastExitStatusProvenance().map(SessionSemanticProvenance::observedAt).orElse(null),
                    snapshot.currentDirectory().map(currentDirectory -> currentDirectory.path()).orElse(""),
                    snapshot.currentDirectory().map(currentDirectory -> currentDirectory.host()).orElse(""),
                    snapshot.currentDirectory().map(currentDirectory -> currentDirectory.expectedHost()).orElse(""),
                    snapshot.currentDirectory().map(currentDirectory -> currentDirectory.hostMismatch()).orElse(false),
                    snapshot.currentDirectory().map(currentDirectory -> currentDirectory.provenance().source()).orElse(""),
                    snapshot.currentDirectory().map(currentDirectory -> currentDirectory.provenance().confidence().name()).orElse(""),
                    snapshot.currentDirectory().map(currentDirectory -> currentDirectory.provenance().observedAt()).orElse(null),
                    snapshot.terminalFeatures().focusReporting(),
                    snapshot.terminalFeatures().cursorShape(),
                    snapshot.terminalFeatures().bracketedPaste(),
                    snapshot.terminalFeatures().synchronizedOutput(),
                    snapshot.terminalFeatures().mouseMode(),
                    snapshot.terminalSize().map(size -> size.columns()).orElse(null),
                    snapshot.terminalSize().map(size -> size.rows()).orElse(null),
                    snapshot.terminalSizeProvenance().map(SessionSemanticProvenance::source).orElse(""),
                    snapshot.terminalSizeProvenance().map(provenance -> provenance.confidence().name()).orElse(""),
                    snapshot.terminalSizeProvenance().map(SessionSemanticProvenance::observedAt).orElse(null),
                    snapshot.terminalFocused().orElse(null),
                    snapshot.terminalFocusProvenance().map(SessionSemanticProvenance::source).orElse(""),
                    snapshot.terminalFocusProvenance().map(provenance -> provenance.confidence().name()).orElse(""),
                    snapshot.terminalFocusProvenance().map(SessionSemanticProvenance::observedAt).orElse(null),
                    snapshot.alternateScreen().orElse(null),
                    snapshot.alternateScreenProvenance().map(SessionSemanticProvenance::source).orElse(""),
                    snapshot.alternateScreenProvenance().map(provenance -> provenance.confidence().name()).orElse(""),
                    snapshot.alternateScreenProvenance().map(SessionSemanticProvenance::observedAt).orElse(null),
                    snapshot.specialKeysSentToServer().orElse(null),
                    snapshot.specialKeyModeProvenance().map(SessionSemanticProvenance::source).orElse(""),
                    snapshot.specialKeyModeProvenance().map(provenance -> provenance.confidence().name()).orElse(""),
                    snapshot.specialKeyModeProvenance().map(SessionSemanticProvenance::observedAt).orElse(null),
                    snapshot.parserPluginId().orElse(""),
                    snapshot.parserPluginProvenance().map(SessionSemanticProvenance::source).orElse(""),
                    snapshot.parserPluginProvenance().map(provenance -> provenance.confidence().name()).orElse(""),
                    snapshot.parserPluginProvenance().map(SessionSemanticProvenance::observedAt).orElse(null),
                    snapshot.terminalIdentity().map(identity -> identity.term()).orElse(""),
                    snapshot.terminalIdentity()
                            .map(identity -> identity.environmentVariableNames())
                            .orElse(List.of()),
                    snapshot.terminalIdentity().map(identity -> identity.provenance().source()).orElse(""),
                    snapshot.terminalIdentity().map(identity -> identity.provenance().confidence().name()).orElse(""),
                    snapshot.terminalIdentity().map(identity -> identity.provenance().observedAt()).orElse(null),
                    snapshot.featurePolicy().map(policy -> policy.pastePolicy()).orElse(""),
                    snapshot.featurePolicy().map(policy -> policy.remoteClipboardPolicy()).orElse(""),
                    snapshot.featurePolicy().map(policy -> policy.hyperlinkPolicy()).orElse(""),
                    snapshot.featurePolicy().map(policy -> policy.inlineGraphicsPolicy()).orElse(""),
                    snapshot.featurePolicyProvenance().map(SessionSemanticProvenance::source).orElse(""),
                    snapshot.featurePolicyProvenance().map(provenance -> provenance.confidence().name()).orElse(""),
                    snapshot.featurePolicyProvenance().map(SessionSemanticProvenance::observedAt).orElse(null),
                    snapshot.updatedAt(),
                    snapshot.discrepancies().size(),
                    snapshot.discrepancies().stream()
                            .map(discrepancy -> discrepancy.type())
                            .distinct()
                            .toList(),
                    snapshot.recentTerminalEvents().size(),
                    snapshot.recentTerminalEvents().stream()
                            .map(event -> event.type().name())
                            .distinct()
                            .toList(),
                    snapshot.recentHyperlinkRanges().size(),
                    snapshot.recentHyperlinkRanges().stream()
                            .map(range -> range.uriScheme())
                            .filter(scheme -> !scheme.isBlank())
                            .distinct()
                            .toList(),
                    snapshot.recentCommandTranscript().size(),
                    (int) snapshot.recentCommandTranscript().stream()
                            .filter(entry -> entry.failed())
                            .count(),
                    snapshot.recentHeuristicObservations().size(),
                    snapshot.recentHeuristicObservations().stream()
                            .map(observation -> observation.kind())
                            .distinct()
                            .toList(),
                    snapshot.recentLocalActivities().size(),
                    snapshot.recentLocalActivities().stream()
                            .map(activity -> activity.type().name())
                            .distinct()
                            .toList());
        }
    }
}
