package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpIncidentHandoff;

public interface IncidentHandoffAccess {
    McpIncidentHandoff.Receipt draft(McpIncidentHandoff.Request request, McpClientIdentity client);
}
