package cz.auderis.audatty.app.mcp;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpRequestContext;
import cz.auderis.audatty.mcp.api.McpSftpActivity;
import cz.auderis.audatty.mcp.api.McpTool;

final class SftpMcpOperations implements McpOperations {
    private final AppMcpSessionRegistry sessions;

    @Inject SftpMcpOperations(AppMcpSessionRegistry sessions) {
        this.sessions = sessions;
    }

    @McpTool(name = "sftp.activity.list", title = "List SFTP activity",
            description = "Read bounded transfer metadata for a visible connection attempt.",
            readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false)
    McpSftpActivity.Result list(McpSessionIdRequest request) {
        return sessions.listSftpActivity(request.sessionId(), McpRequestContext.identity());
    }
}
