package cz.auderis.audatty.app.mcp;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides app mcp capability coverage source test behavior for desktop application code.
 */

class AppMcpCapabilityCoverageSourceTest {

    /**
     * Coordinates the should expose capability coverage inventory helper behavior for the surrounding workflow.
     */
    @Test
    void shouldExposeCapabilityCoverageInventory() {
        // Given
        AppMcpCapabilityCoverageSource source = new AppMcpCapabilityCoverageSource();

        // When
        var capabilities = source.listCapabilities();

        // Then
        assertThat(capabilities)
                .extracting(capability -> capability.code())
                .contains("APP-STATUS", "ACTIVE-SESSIONS", "CONNECTION-DIAGNOSTICS", "TERMINAL-INPUT");
        assertThat(capabilities)
                .filteredOn(capability -> "TERMINAL-INPUT".equals(capability.code()))
                .singleElement()
                .satisfies(capability -> {
                    assertThat(capability.mcpCoverage()).isEqualTo("PARTIAL");
                    assertThat(capability.exposure()).isEqualTo("CONTROL_PLANE");
                });
    }
}
