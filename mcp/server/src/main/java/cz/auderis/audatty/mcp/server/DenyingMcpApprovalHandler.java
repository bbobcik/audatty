package cz.auderis.audatty.mcp.server;

import cz.auderis.audatty.mcp.api.McpApprovalHandler;

public final class DenyingMcpApprovalHandler implements McpApprovalHandler {

    @Override
    public boolean approve(String remoteAddress) {
        return false;
    }
}
