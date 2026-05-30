package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides mcp settings test behavior for persisted settings code.
 */

class McpSettingsTest {

    /**
     * Coordinates the should apply defaults helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(
            textBlock = """
                    , 37701, APPROVAL_DIALOG, X-Audatty-MCP-Token
                    127.0.0.1, 37701, APPROVAL_DIALOG, X-Audatty-MCP-Token
                    """)
    void shouldApplyDefaults(String bindAddress, int port, McpAuthorizationMode mode, String header) {
        // When
        McpSettings settings = new McpSettings(false, bindAddress, port, null, null, null);

        // Then
        assertThat(settings.bindAddress()).isEqualTo("127.0.0.1");
        assertThat(settings.port()).isEqualTo(port);
        assertThat(settings.authorizationMode()).isEqualTo(mode);
        assertThat(settings.accessToken()).isEmpty();
        assertThat(settings.accessTokenHttpHeader()).isEqualTo(header);
    }

    @ParameterizedTest
    @CsvSource(
            textBlock = """
                    0.0.0.0, 37701, MCP bind address must be 127.0.0.1
                    127.0.0.1, 0, MCP port must be between 1 and 65535
                    127.0.0.1, 65536, MCP port must be between 1 and 65535
                    """)
    void shouldRejectInvalidNetworkConfiguration(String bindAddress, int port, String message) {
        assertThatThrownBy(() -> new McpSettings(false, bindAddress, port, McpAuthorizationMode.NONE, "", "X-Test"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(message);
    }
}
