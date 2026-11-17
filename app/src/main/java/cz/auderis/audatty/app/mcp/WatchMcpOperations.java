package cz.auderis.audatty.app.mcp;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.*;
import java.time.Duration;

final class WatchMcpOperations implements McpOperations {
    private final McpWatchService watches;

    @Inject WatchMcpOperations(AppMcpSessionRegistry sessions) { this.watches = sessions.watches(); }

    record Start(@McpArgument(description = "Session ID.", required = true) String sessionId,
                 @McpArgument(description = "Operation ID.", required = true) String operationId) {}
    record Read(@McpArgument(description = "Watch ID.", required = true) String watchId,
                @McpArgument(description = "Last received cursor.") Long afterCursor,
                @McpArgument(description = "Wait time up to five seconds.") Integer timeoutMillis) {}

    @McpTool(name = "terminal.watch.list", title = "List observable operations",
            description = "List operations shared with this client for the selected session.",
            readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false)
    java.util.List<String> list(McpSessionIdRequest request) {
        return watches.list(request.sessionId(), McpRequestContext.identity());
    }

    @McpTool(name = "terminal.watch.start", title = "Watch an operation", description = "Create a bounded operation watch.",
            readOnlyHint = false, destructiveHint = false, idempotentHint = true, openWorldHint = false)
    McpWatch.Page start(Start request) {
        var client = McpRequestContext.identity();
        return watches.read(watches.start(request.sessionId(), request.operationId(), client), 0, client);
    }

    @McpTool(name = "terminal.watch.read", title = "Read watch events", description = "Read events after a cursor.",
            readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false)
    McpWatch.Page read(Read request) {
        return watches.read(request.watchId(), cursor(request), McpRequestContext.identity());
    }

    @McpTool(name = "terminal.watch.wait", title = "Wait for an operation event", description = "Wait for completion or operator attention.",
            readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false)
    McpWatch.Page waitFor(Read request) {
        return watches.waitFor(request.watchId(), cursor(request),
                Duration.ofMillis(request.timeoutMillis() == null ? 5000 : request.timeoutMillis()),
                McpRequestContext.identity());
    }

    private static long cursor(Read request) { return request.afterCursor() == null ? 0 : request.afterCursor(); }
}
