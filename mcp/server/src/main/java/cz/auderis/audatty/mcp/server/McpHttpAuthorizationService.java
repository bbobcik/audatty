package cz.auderis.audatty.mcp.server;

import com.sun.net.httpserver.HttpExchange;
import cz.auderis.audatty.settings.McpSettings;
import cz.auderis.audatty.mcp.api.McpClientIdentity;

/**
 * Defines the contract for mcp http authorization service integrations in MCP server code.
 */

interface McpHttpAuthorizationService {

    McpClientIdentity authorize(HttpExchange exchange, McpSettings settings, McpTokenVerifier token, boolean initialize);

    default void resetApprovals() { }
}
