package cz.auderis.audatty.mcp.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import cz.auderis.audatty.mcp.api.McpRuntimeState;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.McpSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.nio.file.Files;
import java.net.ServerSocket;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;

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
                (exchange, settings, token) -> true,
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

    @Test
    void requiresFreshTransientTokenForEachListener() throws Exception {
        int port;
        try (var reserved = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            port = reserved.getLocalPort();
        }
        Path file = tempDir.resolve("settings.json");
        Files.writeString(file, """
                {"applicationName":"Fixture","lastPort":22,
                 "mcpSettings":{"enabled":true,"port":%d,"authorizationMode":"TOKEN"}}
                """.formatted(port));
        var runtime = new DefaultMcpRuntime(
                new ApplicationSettingsStore(file, new SettingsJsonMapper()),
                _ -> Map.of("status", "accepted"),
                new DefaultMcpHttpAuthorizationService(_ -> false),
                new ObjectMapper());
        String first = "synthetic-ephemeral-token-one";
        String second = "synthetic-ephemeral-token-two";
        try (var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            runtime.start();
            assertThat(runtime.status().state()).isEqualTo(McpRuntimeState.STOPPED);
            start(runtime, first);
            assertThat(status(client, port, first)).isEqualTo(200);
            assertThat(status(client, port, second)).isEqualTo(403);
            assertThat(status(client, port)).isEqualTo(403);
            assertThat(status(client, port, first, first)).isEqualTo(403);
            runtime.stop();

            runtime.start();
            assertThat(runtime.status().state()).isEqualTo(McpRuntimeState.STOPPED);
            start(runtime, second);
            assertThat(status(client, port, first)).isEqualTo(403);
            assertThat(status(client, port, second)).isEqualTo(200);
            assertThat(Files.readString(file)).doesNotContain(first, second, "accessToken");
        } finally {
            runtime.stop();
        }
    }

    private static void start(DefaultMcpRuntime runtime, String token) {
        char[] input = token.toCharArray();
        try {
            runtime.startWithToken(input);
        } finally {
            Arrays.fill(input, '\0');
        }
        assertThat(runtime.status().state()).isEqualTo(McpRuntimeState.RUNNING);
    }

    private static int status(HttpClient client, int port, String... tokens) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/mcp"))
                .timeout(Duration.ofSeconds(5))
                .POST(HttpRequest.BodyPublishers.ofString("{}"));
        for (String token : tokens) {
            request.header(McpSettings.DEFAULT_ACCESS_TOKEN_HTTP_HEADER, token);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
