package cz.auderis.audatty.mcp.api;

import java.time.Instant;
import java.util.List;

public record McpSessionSemanticSnapshot(
        String shellState,
        Integer lastExitStatus,
        String currentDirectoryPath,
        String currentDirectoryHost,
        String expectedHost,
        boolean currentDirectoryHostMismatch,
        boolean focusReporting,
        String cursorShape,
        boolean bracketedPaste,
        boolean synchronizedOutput,
        String mouseMode,
        Instant updatedAt,
        int recentTerminalEventCount,
        List<String> recentTerminalEventTypes,
        int recentLocalActivityCount,
        List<String> recentLocalActivityTypes
) {

    public McpSessionSemanticSnapshot {
        if (shellState == null || shellState.isBlank()) {
            shellState = "UNKNOWN";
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
        if (cursorShape == null || cursorShape.isBlank()) {
            cursorShape = "DEFAULT";
        }
        if (mouseMode == null || mouseMode.isBlank()) {
            mouseMode = "NONE";
        }
        if (updatedAt == null) {
            throw new IllegalArgumentException("Snapshot update time must be specified");
        }
        recentTerminalEventCount = Math.max(0, recentTerminalEventCount);
        recentTerminalEventTypes = recentTerminalEventTypes == null ? List.of() : List.copyOf(recentTerminalEventTypes);
        recentLocalActivityCount = Math.max(0, recentLocalActivityCount);
        recentLocalActivityTypes = recentLocalActivityTypes == null ? List.of() : List.copyOf(recentLocalActivityTypes);
    }

    public static McpSessionSemanticSnapshot unknown(Instant updatedAt) {
        return new McpSessionSemanticSnapshot(
                "UNKNOWN",
                null,
                "",
                "",
                "",
                false,
                false,
                "DEFAULT",
                false,
                false,
                "NONE",
                updatedAt,
                0,
                List.of(),
                0,
                List.of());
    }

}
