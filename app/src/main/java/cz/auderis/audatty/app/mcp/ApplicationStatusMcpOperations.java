package cz.auderis.audatty.app.mcp;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpApplicationStatus;
import cz.auderis.audatty.mcp.api.McpApplicationStatusSource;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpResource;
import cz.auderis.audatty.mcp.api.McpTool;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/**
 * Provides application status mcp operations behavior for desktop application code.
 */

@RequiredArgsConstructor(access = AccessLevel.PACKAGE, onConstructor_ = @Inject)
final class ApplicationStatusMcpOperations implements McpOperations {

    static final String APPLICATION_STATUS_RESOURCE_URI = "audatty://application/status";
    static final String APPLICATION_STATUS_TOOL_NAME = "application.status";

    private final McpApplicationStatusSource statusSource;

    @McpResource(
            uri = APPLICATION_STATUS_RESOURCE_URI,
            name = "Application status",
            description = "Current Audatty application and MCP runtime status.")
    McpApplicationStatus readApplicationStatus() {
        return statusSource.applicationStatus();
    }

    @McpTool(
            name = APPLICATION_STATUS_TOOL_NAME,
            description = "Return current Audatty application and MCP runtime status.",
            title = "Application status",
            readOnlyHint = true,
            destructiveHint = false,
            idempotentHint = true,
            openWorldHint = false)
    McpApplicationStatus applicationStatus() {
        return statusSource.applicationStatus();
    }
}
