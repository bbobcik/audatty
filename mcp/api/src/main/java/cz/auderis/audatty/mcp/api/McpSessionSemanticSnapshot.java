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
        Instant updatedAt,
        int recentTerminalEventCount,
        List<String> recentTerminalEventTypes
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
        if (updatedAt == null) {
            throw new IllegalArgumentException("Snapshot update time must be specified");
        }
        recentTerminalEventCount = Math.max(0, recentTerminalEventCount);
        recentTerminalEventTypes = recentTerminalEventTypes == null ? List.of() : List.copyOf(recentTerminalEventTypes);
    }

    public static McpSessionSemanticSnapshot unknown(Instant updatedAt) {
        return new McpSessionSemanticSnapshot(
                "UNKNOWN",
                null,
                "",
                "",
                "",
                false,
                updatedAt,
                0,
                List.of());
    }

}
