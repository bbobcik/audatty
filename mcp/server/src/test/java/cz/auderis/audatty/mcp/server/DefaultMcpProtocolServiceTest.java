package cz.auderis.audatty.mcp.server;

import cz.auderis.audatty.mcp.api.McpMethodRegistry;
import cz.auderis.audatty.mcp.api.McpResourceDescriptor;
import cz.auderis.audatty.mcp.api.McpToolAnnotations;
import cz.auderis.audatty.mcp.api.McpToolDescriptor;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.assertj.core.api.Assertions.assertThat;

class DefaultMcpProtocolServiceTest {

    private final DefaultMcpProtocolService service = new DefaultMcpProtocolService(
            new FakeRegistry(),
            new SettingsJsonMapper().objectMapper());

    @Test
    void shouldReturnInitializeCapabilities() {
        // When
        Object response = service.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "initialize"));

        // Then
        assertThat(response)
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("result")
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("protocolVersion", "2025-11-25");
    }

    @Test
    void shouldReturnApplicationStatusResource() {
        // When
        Object response = service.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "resources/read",
                "params", Map.of("uri", "audatty://application/status")));

        // Then
        assertThat(response)
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("result")
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("contents")
                .asInstanceOf(LIST)
                .singleElement()
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("text", "{\"appName\":\"Audatty\"}");
    }

    @Test
    void shouldReturnApplicationStatusToolMetadata() {
        // When
        Object response = service.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "tools/list"));

        // Then
        assertThat(response)
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("result")
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("tools")
                .asInstanceOf(LIST)
                .singleElement()
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("name", "application.status");
    }

    @Test
    void shouldSerializeJavaTimeValuesInToolResponse() {
        // Given
        DefaultMcpProtocolService service = new DefaultMcpProtocolService(
                new JavaTimeRegistry(),
                new SettingsJsonMapper().objectMapper());

        // When
        Object response = service.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "tools/call",
                "params", Map.of("name", "sessions.active.list")));

        // Then
        assertThat(response)
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("result")
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("content")
                .asInstanceOf(LIST)
                .singleElement()
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("text")
                .isEqualTo("[{\"sessionStartTimestamp\":\"2026-05-28T12:00:00Z\"}]");
    }

    @Test
    void shouldPassToolArgumentsToRegistry() {
        // When
        Object response = service.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "tools/call",
                "params", Map.of(
                        "name", "application.status",
                        "arguments", Map.of("sessionId", "session-1"))));

        // Then
        assertThat(response)
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("result")
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("content")
                .asInstanceOf(LIST)
                .singleElement()
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("text")
                .isEqualTo("{\"sessionId\":\"session-1\"}");
    }

    private static final class FakeRegistry implements McpMethodRegistry {

        @Override
        public List<McpResourceDescriptor> listResources() {
            return List.of(new McpResourceDescriptor(
                    "audatty://application/status",
                    "Application status",
                    "Current status.",
                    "application/json"));
        }

        @Override
        public Object readResource(String uri) {
            return Map.of("appName", "Audatty");
        }

        @Override
        public List<McpToolDescriptor> listTools() {
            return List.of(new McpToolDescriptor(
                    "application.status",
                    "Current status.",
                    Map.of("type", "object"),
                    new McpToolAnnotations("Application status", true, false, true, false)));
        }

        @Override
        public Object callTool(String name, Map<String, Object> arguments) {
            if (arguments.isEmpty()) {
                return Map.of("appName", "Audatty");
            }
            return arguments;
        }
    }

    private static final class JavaTimeRegistry implements McpMethodRegistry {

        @Override
        public List<McpResourceDescriptor> listResources() {
            return List.of();
        }

        @Override
        public Object readResource(String uri) {
            return List.of();
        }

        @Override
        public List<McpToolDescriptor> listTools() {
            return List.of();
        }

        @Override
        public Object callTool(String name, Map<String, Object> arguments) {
            return List.of(Map.of("sessionStartTimestamp", Instant.parse("2026-05-28T12:00:00Z")));
        }
    }
}
