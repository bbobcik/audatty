package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpProbeComparison;
import java.util.Map;
import java.util.Optional;

public interface ProbeEvidenceSource {
    record ProbeEvidence(McpProbeComparison.Observation observation, Map<String, String> fields) {}
    Optional<ProbeEvidence> readRetainedObservation(String operationId, McpClientIdentity client);
}
