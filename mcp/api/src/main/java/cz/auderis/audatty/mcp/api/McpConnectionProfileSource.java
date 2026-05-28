package cz.auderis.audatty.mcp.api;

import java.util.List;

public interface McpConnectionProfileSource {

    List<McpConnectionProfileSummary> listConnectionProfiles();
}
