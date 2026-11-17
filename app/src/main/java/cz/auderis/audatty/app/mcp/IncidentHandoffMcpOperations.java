package cz.auderis.audatty.app.mcp;

import com.google.inject.Inject;
import cz.auderis.audatty.mcp.api.McpArgument;
import cz.auderis.audatty.mcp.api.McpCommandEvidence;
import cz.auderis.audatty.mcp.api.McpIncidentHandoff;
import cz.auderis.audatty.mcp.api.McpOperations;
import cz.auderis.audatty.mcp.api.McpRequestContext;
import cz.auderis.audatty.mcp.api.McpTool;

import java.util.List;

final class IncidentHandoffMcpOperations implements McpOperations {
    private final IncidentHandoffAccess service;

    @Inject IncidentHandoffMcpOperations(IncidentHandoffAccess service) { this.service = service; }

    record Draft(
            @McpArgument(description = "The operator's session ID.", required = true) String sessionId,
            @McpArgument(description = "Reviewed command operation IDs in this session.") List<String> commandOperationIds,
            @McpArgument(description = "Retained typed probe operation IDs.") List<String> probeOperationIds,
            @McpArgument(description = "A short proposed note.") String note) {}

    @McpTool(name = "operator.handoff.draft", title = "Draft an incident handoff",
            description = "Open a local review of evidence references and a proposed note.",
            readOnlyHint = false, destructiveHint = false, idempotentHint = false, openWorldHint = false)
    McpIncidentHandoff.Receipt draft(Draft request) {
        var commands = request.commandOperationIds() == null ? List.<McpCommandEvidence.Ref>of()
                : request.commandOperationIds().stream()
                .map(id -> new McpCommandEvidence.Ref(request.sessionId(), id, "")).toList();
        return service.draft(new McpIncidentHandoff.Request(request.sessionId(), commands,
                request.probeOperationIds(), request.note()), McpRequestContext.identity());
    }
}
