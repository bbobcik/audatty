package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.app.session.McpTerminalInputTarget;
import cz.auderis.audatty.app.semantic.SessionSemanticStateSource;
import cz.auderis.audatty.mcp.api.McpActiveSessionSummary;
import cz.auderis.audatty.mcp.api.McpSessionSemanticSnapshot;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** Immutable registry entry for one live session and its profile authority. */
record RegisteredMcpSession(
        String sessionId,
        String savedServerId,
        String title,
        String remoteHost,
        int remotePort,
        String username,
        Instant sessionStartTimestamp,
        String connectionState,
        Object profileIdentity,
        boolean selected,
        boolean alternateScreen,
        boolean specialKeyMode,
        SessionSemanticStateSource semanticStateSource,
        McpTerminalInputTarget terminalInputTarget
) {

    RegisteredMcpSession withStatus(String state, boolean alternate, boolean specialKeys) {
        return new RegisteredMcpSession(
                sessionId,
                savedServerId,
                title,
                remoteHost,
                remotePort,
                username,
                sessionStartTimestamp,
                state,
                profileIdentity,
                selected,
                alternate,
                specialKeys,
                semanticStateSource,
                terminalInputTarget);
    }

    RegisteredMcpSession withSelected(boolean selected) {
        return new RegisteredMcpSession(
                sessionId,
                savedServerId,
                title,
                remoteHost,
                remotePort,
                username,
                sessionStartTimestamp,
                connectionState,
                profileIdentity,
                selected,
                alternateScreen,
                specialKeyMode,
                semanticStateSource,
                terminalInputTarget);
    }

    RegisteredMcpSession withSemanticStateSource(SessionSemanticStateSource semanticStateSource) {
        return new RegisteredMcpSession(
                sessionId,
                savedServerId,
                title,
                remoteHost,
                remotePort,
                username,
                sessionStartTimestamp,
                connectionState,
                profileIdentity,
                selected,
                alternateScreen,
                specialKeyMode,
                semanticStateSource,
                terminalInputTarget);
    }

    RegisteredMcpSession withTerminalInputTarget(McpTerminalInputTarget terminalInputTarget) {
        return new RegisteredMcpSession(
                sessionId,
                savedServerId,
                title,
                remoteHost,
                remotePort,
                username,
                sessionStartTimestamp,
                connectionState,
                profileIdentity,
                selected,
                alternateScreen,
                specialKeyMode,
                semanticStateSource,
                terminalInputTarget);
    }

    McpActiveSessionSummary toSummary(Instant now) {
        return new McpActiveSessionSummary(
                sessionId,
                savedServerId,
                title,
                connectionState,
                Duration.between(sessionStartTimestamp, now)
                        .toMillis(),
                sessionStartTimestamp,
                selected,
                alternateScreen,
                specialKeyMode,
                remoteHost,
                remotePort,
                username,
                semanticSnapshot(now));
    }

    McpSessionSemanticSnapshot semanticSnapshot(Instant now) {
        return semanticStateSource == null ? summarySemanticSnapshot(now)
                : McpSessionSemanticProjection.from(semanticStateSource.snapshot());
    }

    private McpSessionSemanticSnapshot summarySemanticSnapshot(Instant now) {
        return new McpSessionSemanticSnapshot(
                sessionId,
                savedServerId,
                title,
                remoteHost,
                remotePort,
                username,
                "app-session",
                "HIGH",
                sessionStartTimestamp,
                sessionStartTimestamp,
                selected,
                sessionStartTimestamp,
                "app-session",
                "HIGH",
                now,
                connectionState,
                "app-session",
                "HIGH",
                now,
                "UNKNOWN",
                "",
                "",
                null,
                null,
                "",
                "",
                null,
                "",
                "",
                remoteHost,
                false,
                "",
                "",
                null,
                false,
                "DEFAULT",
                false,
                false,
                "NONE",
                null,
                null,
                "",
                "",
                null,
                null,
                "",
                "",
                null,
                alternateScreen,
                "app-session",
                "HIGH",
                now,
                specialKeyMode,
                "app-session",
                "HIGH",
                now,
                "",
                "",
                "",
                null,
                "",
                List.of(),
                "",
                "",
                null,
                "",
                "",
                "",
                "",
                "",
                "",
                null,
                now,
                0,
                List.of(),
                0,
                List.of(),
                0,
                List.of(),
                0,
                0,
                0,
                List.of(),
                0,
                List.of());
    }
}
