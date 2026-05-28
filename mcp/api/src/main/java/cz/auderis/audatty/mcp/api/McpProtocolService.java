package cz.auderis.audatty.mcp.api;

import java.util.Map;

public interface McpProtocolService {

    Object handle(Map<String, Object> request);
}
