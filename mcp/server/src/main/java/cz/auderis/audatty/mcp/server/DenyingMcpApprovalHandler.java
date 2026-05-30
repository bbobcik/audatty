package cz.auderis.audatty.mcp.server;

import cz.auderis.audatty.mcp.api.McpApprovalHandler;
import lombok.extern.slf4j.Slf4j;

/**
 * Provides denying mcp approval handler behavior for MCP server code.
 */

@Slf4j
public final class DenyingMcpApprovalHandler implements McpApprovalHandler {

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean approve(String remoteAddress) {
        log.warn("MCP approval denied by default handler remoteAddress={}", remoteAddress);
        return false;
    }
}
