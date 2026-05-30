package cz.auderis.audatty.mcp.api;

import java.time.Instant;
import java.util.List;

/**
 * Carries mcp session semantic snapshot data across MCP API boundaries.
 */

public record McpSessionSemanticSnapshot(
        String sessionId,
        String savedServerId,
        String sessionTitle,
        String remoteHost,
        int remotePort,
        String username,
        String identitySource,
        String identityConfidence,
        Instant identityObservedAt,
        Instant sessionStartedAt,
        Boolean selected,
        Instant lastActivityAt,
        String runtimeSource,
        String runtimeConfidence,
        Instant runtimeObservedAt,
        String connectionState,
        String connectionStateSource,
        String connectionStateConfidence,
        Instant connectionStateObservedAt,
        String shellState,
        String shellStateSource,
        String shellStateConfidence,
        Instant shellStateObservedAt,
        Integer lastExitStatus,
        String lastExitStatusSource,
        String lastExitStatusConfidence,
        Instant lastExitStatusObservedAt,
        String currentDirectoryPath,
        String currentDirectoryHost,
        String expectedHost,
        boolean currentDirectoryHostMismatch,
        String currentDirectorySource,
        String currentDirectoryConfidence,
        Instant currentDirectoryObservedAt,
        boolean focusReporting,
        String cursorShape,
        boolean bracketedPaste,
        boolean synchronizedOutput,
        String mouseMode,
        Integer terminalColumns,
        Integer terminalRows,
        String terminalSizeSource,
        String terminalSizeConfidence,
        Instant terminalSizeObservedAt,
        Boolean terminalFocused,
        String terminalFocusSource,
        String terminalFocusConfidence,
        Instant terminalFocusObservedAt,
        Boolean alternateScreen,
        String alternateScreenSource,
        String alternateScreenConfidence,
        Instant alternateScreenObservedAt,
        Boolean specialKeysSentToServer,
        String specialKeyModeSource,
        String specialKeyModeConfidence,
        Instant specialKeyModeObservedAt,
        String parserPluginId,
        String parserPluginSource,
        String parserPluginConfidence,
        Instant parserPluginObservedAt,
        String terminalTerm,
        List<String> terminalEnvironmentVariableNames,
        String terminalIdentitySource,
        String terminalIdentityConfidence,
        Instant terminalIdentityObservedAt,
        String pastePolicy,
        String remoteClipboardPolicy,
        String hyperlinkPolicy,
        String inlineGraphicsPolicy,
        String featurePolicySource,
        String featurePolicyConfidence,
        Instant featurePolicyObservedAt,
        Instant updatedAt,
        int semanticDiscrepancyCount,
        List<String> semanticDiscrepancyTypes,
        int recentTerminalEventCount,
        List<String> recentTerminalEventTypes,
        int recentHyperlinkRangeCount,
        List<String> recentHyperlinkUriSchemes,
        int recentCommandTranscriptCount,
        int recentFailedCommandCount,
        int recentHeuristicObservationCount,
        List<String> recentHeuristicObservationKinds,
        int recentLocalActivityCount,
        List<String> recentLocalActivityTypes
) {

    public McpSessionSemanticSnapshot {
        if (sessionId == null) {
            sessionId = "";
        }
        if (savedServerId == null) {
            savedServerId = "";
        }
        if (sessionTitle == null) {
            sessionTitle = "";
        }
        if (remoteHost == null) {
            remoteHost = "";
        }
        if (username == null) {
            username = "";
        }
        if (identitySource == null) {
            identitySource = "";
        }
        if (identityConfidence == null) {
            identityConfidence = "";
        }
        if (runtimeSource == null) {
            runtimeSource = "";
        }
        if (runtimeConfidence == null) {
            runtimeConfidence = "";
        }
        if (connectionState == null) {
            connectionState = "";
        }
        if (connectionStateSource == null) {
            connectionStateSource = "";
        }
        if (connectionStateConfidence == null) {
            connectionStateConfidence = "";
        }
        if (shellState == null || shellState.isBlank()) {
            shellState = "UNKNOWN";
        }
        if (shellStateSource == null) {
            shellStateSource = "";
        }
        if (shellStateConfidence == null) {
            shellStateConfidence = "";
        }
        if (lastExitStatusSource == null) {
            lastExitStatusSource = "";
        }
        if (lastExitStatusConfidence == null) {
            lastExitStatusConfidence = "";
        }
        if (currentDirectoryPath == null) {
            currentDirectoryPath = "";
        }
        if (currentDirectoryHost == null) {
            currentDirectoryHost = "";
        }
        if (expectedHost == null) {
            expectedHost = "";
        }
        if (currentDirectorySource == null) {
            currentDirectorySource = "";
        }
        if (currentDirectoryConfidence == null) {
            currentDirectoryConfidence = "";
        }
        if (cursorShape == null || cursorShape.isBlank()) {
            cursorShape = "DEFAULT";
        }
        if (mouseMode == null || mouseMode.isBlank()) {
            mouseMode = "NONE";
        }
        if (terminalSizeSource == null) {
            terminalSizeSource = "";
        }
        if (terminalSizeConfidence == null) {
            terminalSizeConfidence = "";
        }
        if (terminalFocusSource == null) {
            terminalFocusSource = "";
        }
        if (terminalFocusConfidence == null) {
            terminalFocusConfidence = "";
        }
        if (alternateScreenSource == null) {
            alternateScreenSource = "";
        }
        if (alternateScreenConfidence == null) {
            alternateScreenConfidence = "";
        }
        if (specialKeyModeSource == null) {
            specialKeyModeSource = "";
        }
        if (specialKeyModeConfidence == null) {
            specialKeyModeConfidence = "";
        }
        if (parserPluginId == null) {
            parserPluginId = "";
        }
        if (parserPluginSource == null) {
            parserPluginSource = "";
        }
        if (parserPluginConfidence == null) {
            parserPluginConfidence = "";
        }
        if (terminalTerm == null) {
            terminalTerm = "";
        }
        terminalEnvironmentVariableNames = terminalEnvironmentVariableNames == null
                ? List.of()
                : List.copyOf(terminalEnvironmentVariableNames);
        if (terminalIdentitySource == null) {
            terminalIdentitySource = "";
        }
        if (terminalIdentityConfidence == null) {
            terminalIdentityConfidence = "";
        }
        if (pastePolicy == null) {
            pastePolicy = "";
        }
        if (remoteClipboardPolicy == null) {
            remoteClipboardPolicy = "";
        }
        if (hyperlinkPolicy == null) {
            hyperlinkPolicy = "";
        }
        if (inlineGraphicsPolicy == null) {
            inlineGraphicsPolicy = "";
        }
        if (featurePolicySource == null) {
            featurePolicySource = "";
        }
        if (featurePolicyConfidence == null) {
            featurePolicyConfidence = "";
        }
        if (updatedAt == null) {
            throw new IllegalArgumentException("Snapshot update time must be specified");
        }
        semanticDiscrepancyCount = Math.max(0, semanticDiscrepancyCount);
        semanticDiscrepancyTypes = semanticDiscrepancyTypes == null ? List.of() : List.copyOf(semanticDiscrepancyTypes);
        recentTerminalEventCount = Math.max(0, recentTerminalEventCount);
        recentTerminalEventTypes = recentTerminalEventTypes == null ? List.of() : List.copyOf(recentTerminalEventTypes);
        recentHyperlinkRangeCount = Math.max(0, recentHyperlinkRangeCount);
        recentHyperlinkUriSchemes = recentHyperlinkUriSchemes == null ? List.of() : List.copyOf(recentHyperlinkUriSchemes);
        recentCommandTranscriptCount = Math.max(0, recentCommandTranscriptCount);
        recentFailedCommandCount = Math.max(0, recentFailedCommandCount);
        recentHeuristicObservationCount = Math.max(0, recentHeuristicObservationCount);
        recentHeuristicObservationKinds = recentHeuristicObservationKinds == null ? List.of() : List.copyOf(recentHeuristicObservationKinds);
        recentLocalActivityCount = Math.max(0, recentLocalActivityCount);
        recentLocalActivityTypes = recentLocalActivityTypes == null ? List.of() : List.copyOf(recentLocalActivityTypes);
    }

    /**
     * Handles the unknown operation.
     */
    public static McpSessionSemanticSnapshot unknown(Instant updatedAt) {
        return new McpSessionSemanticSnapshot(
                "",
                "",
                "",
                "",
                0,
                "",
                "",
                "",
                null,
                null,
                null,
                null,
                "",
                "",
                null,
                "",
                "",
                "",
                null,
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
                "",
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
                null,
                "",
                "",
                null,
                null,
                "",
                "",
                null,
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
                updatedAt,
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
