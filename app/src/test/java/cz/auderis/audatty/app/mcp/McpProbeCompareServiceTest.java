package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.mcp.api.McpProbeComparison;
import cz.auderis.audatty.mcp.api.McpProbeRunResult;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.Instant;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;

class McpProbeCompareServiceTest {
    @org.junit.jupiter.api.Test
    void comparesObservedInactiveServiceWithoutChangingItsExecutionStatus() {
        var active = new McpProbeRunResult(true, "COMPLETED", "left", "left", "ssh-service", "SUCCEEDED",
                1L, 0, 7, 0, Map.of("state", "active"));
        var inactive = new McpProbeRunResult(true, "COMPLETED", "right", "right", "ssh-service", "FAILED",
                1L, 3, 9, 0, Map.of("state", "inactive"));
        var result = McpProbeCompareService.compare(active, Instant.EPOCH, inactive, Instant.EPOCH.plusSeconds(1));
        assertThat(result.status()).isEqualTo("COMPARED");
        assertThat(result.right().status()).isEqualTo("FAILED");
        assertThat(result.fields()).containsExactly(new McpProbeComparison.FieldDiff("state", "active", "inactive"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUCCEEDED", "UNKNOWN", "TIMED_OUT"})
    void comparesOnlyEquivalentTypedObservations(String rightStatus) {
        var result = McpProbeCompareService.compare(
                probe("left", "SUCCEEDED", "6.6.1"), Instant.EPOCH,
                probe("right", rightStatus, "6.6.2"), Instant.EPOCH.plusSeconds(1));
        if ("SUCCEEDED".equals(rightStatus)) {
            assertThat(result.status()).isEqualTo("COMPARED");
            assertThat(result.fields()).containsExactly(new McpProbeComparison.FieldDiff("version", "6.6.1", "6.6.2"));
        } else {
            assertThat(result.status()).isEqualTo("INCOMPARABLE");
            assertThat(result.fields()).isEmpty();
        }
        assertThat(result.left().source()).isEqualTo("SSH_NO_PTY_PROBE");
        assertThat(result.right().observedAt()).isEqualTo(Instant.EPOCH.plusSeconds(1));
    }

    private static McpProbeRunResult probe(String name, String status, String version) {
        return new McpProbeRunResult(true, "COMPLETED", name, name, "kernel-version", status,
                1L, 0, 12, 0, Map.of("version", version));
    }
}
