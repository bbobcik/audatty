package cz.auderis.audatty.mcp.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import cz.auderis.audatty.mcp.api.McpRuntimeState;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides default mcp runtime test behavior for MCP server code.
 */

class DefaultMcpRuntimeTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldRemainDisabledWhenMcpSettingsAreDisabledByDefault() {
        // Given
        DefaultMcpRuntime runtime = new DefaultMcpRuntime(
                new ApplicationSettingsStore(tempDir.resolve("settings.json"), new SettingsJsonMapper()),
                request -> null,
                (exchange, settings) -> true,
                new ObjectMapper());

        // When
        runtime.start();

        // Then
        assertThat(runtime.status()
                          .state()).isEqualTo(McpRuntimeState.DISABLED);
        assertThat(runtime.status()
                          .bindAddress()).isEqualTo("127.0.0.1");
        assertThat(runtime.status()
                          .port()).isEqualTo(37_701);
    }
}
