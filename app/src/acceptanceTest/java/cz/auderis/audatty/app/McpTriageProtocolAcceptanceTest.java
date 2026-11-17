package cz.auderis.audatty.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Guice;
import cz.auderis.audatty.mcp.api.McpRuntime;
import cz.auderis.audatty.mcp.api.McpRuntimeState;
import cz.auderis.audatty.settings.McpAccessPreset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

class McpTriageProtocolAcceptanceTest {
    @TempDir Path directory;
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void reviewedProfileBlocksEachDirectInputThroughTheHttpRegistry() throws Exception {
        int port;
        try (var socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = socket.getLocalPort();
        }
        Files.writeString(directory.resolve("settings.json"), """
                {"applicationName":"MCP fixture","lastPort":22,
                 "mcpSettings":{"enabled":true,"port":%d,"authorizationMode":"TOKEN"}}
                """.formatted(port));
        var injector = Guice.createInjector(new AudattyModule(directory));
        var registry = injector.getInstance(AppMcpSessionRegistry.class);
        AppMcpAuthorityFixture.setPreset(registry, McpAccessPreset.REVIEWED_CONTROL_AND_PROBES);
        registry.register("session-1", "profile-1", "fixture", "prod.example.test", 22, "ops");
        registry.updateTerminalInputTarget("session-1", new McpTerminalInputTarget() {
            @Override public boolean sendMcpText(String text, BooleanSupplier permitted) {
                throw new AssertionError("Unexpected text dispatch");
            }
            @Override public boolean sendMcpKeys(List<String> keys, BooleanSupplier permitted) {
                throw new AssertionError("Unexpected key dispatch");
            }
            @Override public boolean sendMcpPaste(String text, BooleanSupplier permitted) {
                throw new AssertionError("Unexpected paste dispatch");
            }
            @Override public boolean submitMcpCommand(String text, String id, BooleanSupplier permitted) {
                throw new AssertionError("Unexpected command dispatch");
            }
        });
        var runtime = injector.getInstance(McpRuntime.class);
        char[] token = "synthetic-localhost-fixture".toCharArray();
        try (var http = HttpClient.newHttpClient()) {
            runtime.startWithToken(token);
            assertThat(runtime.status().state()).isEqualTo(McpRuntimeState.RUNNING);
            assertThat(request(http, port, token, "initialize", Map.of("protocolVersion", "2025-11-25"))
                    .path("result").path("protocolVersion").asText()).isEqualTo("2025-11-25");
            assertThat(request(http, port, token, "tools/list", Map.of()).toString()).contains("terminal.command.stage", "sftp.activity.list");
            assertThat(call(http, port, token, "sessions.control_grant.request", Map.of()).path("granted").asBoolean()).isTrue();
            assertThat(call(http, port, token, "sftp.activity.list", Map.of()).path("status").asText())
                    .isEqualTo("UNAVAILABLE");
            assertThat(call(http, port, token, "terminal.command.cancel", Map.of()).path("reasonCode").asText())
                    .isEqualTo("OPERATION_ID_REQUIRED");
            var inputs = Map.of(
                    "terminal.text.send", Map.<String, Object>of("text", "pwd"),
                    "terminal.keys.send", Map.<String, Object>of("keys", List.of("Enter")),
                    "terminal.paste.send", Map.<String, Object>of("text", "pwd"),
                    "terminal.command.run", Map.<String, Object>of("command", "pwd"));
            for (var input : inputs.entrySet()) {
                var result = call(http, port, token, input.getKey(), input.getValue());
                assertThat(result.path("reasonCode").asText()).isEqualTo("REVIEW_REQUIRED");
                assertThat(result.path("message").asText()).contains("terminal.command.stage");
            }
        } finally {
            Arrays.fill(token, '\0');
            runtime.stop();
        }
    }

    private JsonNode call(HttpClient http, int port, char[] token, String tool, Map<String, Object> arguments)
            throws Exception {
        var scoped = new java.util.HashMap<>(arguments);
        scoped.put("sessionId", "session-1");
        var response = request(http, port, token, "tools/call", Map.of("name", tool, "arguments", scoped));
        return json.readTree(response.path("result").path("content").path(0).path("text").asText());
    }

    private JsonNode request(HttpClient http, int port, char[] token, String method, Map<String, ?> params)
            throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/mcp"))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header("X-Audatty-MCP-Token", new String(token))
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                        Map.of("jsonrpc", "2.0", "id", 1, "method", method, "params", params))))
                .build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }
}
