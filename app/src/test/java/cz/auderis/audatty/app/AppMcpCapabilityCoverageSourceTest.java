package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AppMcpCapabilityCoverageSourceTest {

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
                    assertThat(capability.mcpCoverage()).isEqualTo("DEFERRED");
                    assertThat(capability.exposure()).isEqualTo("CONTROL_PLANE");
                });
    }
}
