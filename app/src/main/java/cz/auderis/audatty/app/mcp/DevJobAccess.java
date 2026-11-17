package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpDevJob;

public interface DevJobAccess {
    McpDevJob.Result open(McpDevJob.OpenRequest request, McpClientIdentity client);
    McpDevJob.Result run(String instanceId, String recipeId, McpClientIdentity client);
    McpDevJob.Result status(String operationId, McpClientIdentity client);
    McpDevJob.Result stop(String instanceId, McpClientIdentity client);
}
