package cz.auderis.audatty.mcp.server;

import cz.auderis.audatty.mcp.api.McpMethodRegistry;
import cz.auderis.audatty.mcp.api.McpResourceDescriptor;
import cz.auderis.audatty.mcp.api.McpToolAnnotations;
import cz.auderis.audatty.mcp.api.McpToolDescriptor;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides default mcp protocol service test behavior for MCP server code.
 */

class DefaultMcpProtocolServiceTest {
    @Test
    void answersTemplateDiscoveryForAStaticResourceCatalog() {
        assertThat(service.handle(Map.of("jsonrpc", "2.0", "id", 1, "method", "resources/templates/list")))
                .isEqualTo(Map.of("jsonrpc", "2.0", "id", 1, "result", Map.of("resourceTemplates", List.of())));
    }

    @Test
    void reportsUnknownMethodsWithoutEchoingTheRequest() {
        assertThat(service.handle(Map.of("jsonrpc", "2.0", "id", 2, "method", "unknown/private")))
                .isEqualTo(Map.of("jsonrpc", "2.0", "id", 2,
                        "error", Map.of("code", -32601, "message", "Method not found")));
    }

    private final DefaultMcpProtocolService service = new DefaultMcpProtocolService(
            new FakeRegistry(),
            new SettingsJsonMapper().objectMapper());

    /**
     * Coordinates the should return initialize capabilities helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReturnInitializeCapabilities() {
        // When
        Map<String, Object> request = Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "initialize");
        Object response = service.handle(request);

        // Then
        assertThat(response)
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("result")
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("protocolVersion", "2025-11-25");
    }

    /**
     * Verifies protocol negotiation in the initialize response.
     */
    @ParameterizedTest
    @CsvSource({
            "2025-11-25, 2025-11-25",
            "2025-06-18, 2025-06-18",
            "2024-11-05, 2025-11-25"
    })
    void shouldNegotiateInitializeProtocolVersion(String requestedVersion, String expectedVersion) {
        // When
        Map<String, Object> request = Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "initialize",
                "params", Map.of("protocolVersion", requestedVersion));
        Object response = service.handle(request);

        // Then
        assertThat(response)
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("result")
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("protocolVersion", expectedVersion);
    }

    /**
     * Coordinates the should return initialize description helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReturnInitializeDescription() {
        // When
        Map<String, Object> request = Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "initialize");
        Object response = service.handle(request);

        // Then
        assertThat(response)
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .extractingByKey("result")
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .satisfies(result -> {
                    String expectedVersion = System.getProperty("audatty.expectedVersion");
                    assertThat(expectedVersion).isNotBlank();
                    assertThat(result.get("serverInfo"))
                            .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                            .extractingByKey("version")
                            .isEqualTo(expectedVersion);
                    assertThat(result.get("instructions"))
                            .asString()
                            .contains("control grant")
                            .contains("terminal.command.wait")
                            .contains("Do not expect this interface to expose raw terminal transcripts");
                    assertThat(result.get("serverInfo"))
                            .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                            .extractingByKey("description")
                            .asString()
                            .contains("desktop SSH terminal")
                            .contains("diagnostics")
                            .contains("SSH probes")
                            .contains("host-key verification");
                });
    }

    /**
     * Coordinates the should return application status resource helper behavior for the surrounding workflow.
     */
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

    /**
     * Coordinates the should return application status tool metadata helper behavior for the surrounding workflow.
     */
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

    /**
     * Coordinates the should serialize java time values in tool response helper behavior for the surrounding workflow.
     */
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

    /**
     * Coordinates the should pass tool arguments to registry helper behavior for the surrounding workflow.
     */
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

    /**
     * Provides fake registry behavior for MCP server code.
     */
    private static final class FakeRegistry implements McpMethodRegistry {

        /**
         * {@inheritDoc}
         */
        @Override
        public List<McpResourceDescriptor> listResources() {
            return List.of(new McpResourceDescriptor(
                    "audatty://application/status",
                    "Application status",
                    "Current status.",
                    "application/json"));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Object readResource(String uri) {
            return Map.of("appName", "Audatty");
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public List<McpToolDescriptor> listTools() {
            return List.of(new McpToolDescriptor(
                    "application.status",
                    "Current status.",
                    Map.of("type", "object"),
                    new McpToolAnnotations("Application status", true, false, true, false)));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Object callTool(String name, Map<String, Object> arguments) {

            /**
             * Provides java time registry behavior for MCP server code.
             */
            if (arguments.isEmpty()) {
                return Map.of("appName", "Audatty");
            }
            return arguments;
        }
    }

    /**
     * Provides java time registry behavior for the surrounding package.
     */
    private static final class JavaTimeRegistry implements McpMethodRegistry {

        /**
         * {@inheritDoc}
         */
        @Override
        public List<McpResourceDescriptor> listResources() {
            return List.of();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Object readResource(String uri) {
            return List.of();
        }

        /**
         * {@inheritDoc}
         */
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
