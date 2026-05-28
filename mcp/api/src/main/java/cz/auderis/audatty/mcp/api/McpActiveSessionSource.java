package cz.auderis.audatty.mcp.api;

import java.util.List;

public interface McpActiveSessionSource {

    List<McpActiveSessionSummary> listActiveSessions();
}
