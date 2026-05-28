package cz.auderis.audatty.mcp.server;

import com.sun.net.httpserver.HttpExchange;
import cz.auderis.audatty.settings.McpSettings;

interface McpHttpAuthorizationService {

    boolean isAuthorized(HttpExchange exchange, McpSettings settings);
}
