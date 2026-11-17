package cz.auderis.audatty.app.mcp;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpArgument;
import cz.auderis.audatty.mcp.api.McpDevJob;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpRequestContext;
import cz.auderis.audatty.mcp.api.McpTool;

final class DevJobMcpOperations implements McpOperations {
    private final DevJobAccess jobs;

    @Inject DevJobMcpOperations(DevJobAccess jobs) { this.jobs = jobs; }

    record Open(@McpArgument(description = "Development session ID.", required = true) String sessionId,
                @McpArgument(description = "Directory within the fixture workspace.") String relativeDirectory) {}
    record Run(@McpArgument(description = "Development job instance ID.", required = true) String instanceId,
               @McpArgument(description = "The fixed fixture recipe.", required = true) String recipeId) {}
    record Instance(@McpArgument(description = "Development job instance ID.", required = true) String instanceId) {}
    record Status(@McpArgument(description = "Development operation ID.", required = true) String operationId) {}

    @McpTool(name = "dev_jobs.open", title = "Open development job session", description = "Open the opted-in development fixture.",
            readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = true)
    McpDevJob.Result open(Open request) {
        return jobs.open(new McpDevJob.OpenRequest(request.sessionId(), request.relativeDirectory()), McpRequestContext.identity());
    }

    @McpTool(name = "dev_jobs.run", title = "Run development fixture recipe", description = "Run a named fixture recipe.",
            readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = true)
    McpDevJob.Result run(Run request) {
        return jobs.run(request.instanceId(), request.recipeId(), McpRequestContext.identity());
    }

    @McpTool(name = "dev_jobs.status", title = "Read development job status", description = "Read a development operation receipt.",
            readOnlyHint = true, destructiveHint = false, idempotentHint = true, openWorldHint = false)
    McpDevJob.Result status(Status request) {
        return jobs.status(request.operationId(), McpRequestContext.identity());
    }

    @McpTool(name = "dev_jobs.stop", title = "Stop development job session", description = "Request stop of the development job.",
            readOnlyHint = false, destructiveHint = true, idempotentHint = true, openWorldHint = true)
    McpDevJob.Result stop(Instance request) {
        return jobs.stop(request.instanceId(), McpRequestContext.identity());
    }
}
