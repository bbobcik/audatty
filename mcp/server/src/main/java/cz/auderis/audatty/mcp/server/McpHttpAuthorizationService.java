package cz.auderis.audatty.mcp.server;

import com.sun.net.httpserver.HttpExchange;
import cz.auderis.audatty.settings.McpSettings;

/**
 * Defines the contract for mcp http authorization service integrations in MCP server code.
 */

interface McpHttpAuthorizationService {

    boolean isAuthorized(HttpExchange exchange, McpSettings settings, McpTokenVerifier token);
}
