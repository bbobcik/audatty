package cz.auderis.audatty.mcp.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import cz.auderis.audatty.mcp.api.McpMethodRegistry;
import cz.auderis.audatty.mcp.api.McpResourceDescriptor;
import cz.auderis.audatty.mcp.api.McpToolAnnotations;
import cz.auderis.audatty.mcp.api.McpToolDescriptor;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.assertj.core.api.Assertions.assertThat;

class DefaultMcpProtocolServiceTest {

    private final DefaultMcpProtocolService service = new DefaultMcpProtocolService(new FakeRegistry(), new ObjectMapper());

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
        public Object callTool(String name) {
            return Map.of("appName", "Audatty");
        }
    }
}
