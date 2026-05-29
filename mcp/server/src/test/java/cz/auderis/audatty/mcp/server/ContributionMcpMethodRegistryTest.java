package cz.auderis.audatty.mcp.server;

import cz.auderis.audatty.mcp.api.McpEndpointContribution;
import cz.auderis.audatty.mcp.api.McpResourceDescriptor;
import cz.auderis.audatty.mcp.api.McpToolAnnotations;
import cz.auderis.audatty.mcp.api.McpToolDescriptor;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ContributionMcpMethodRegistryTest {

    @Test
    void shouldRegisterResourcesAndReadThem() {
        // Given
        ContributionMcpMethodRegistry registry = new ContributionMcpMethodRegistry(Set.of(new StatusContribution()));

        // When / Then
        assertThat(registry.listResources())
                .singleElement()
                .satisfies(resource -> {
                    assertThat(resource.uri()).isEqualTo("audatty://application/status");
                    assertThat(resource.name()).isEqualTo("Application status");
                    assertThat(resource.mimeType()).isEqualTo("application/json");
                });
        assertThat(registry.readResource("audatty://application/status")).isEqualTo(Map.of("state", "running"));
    }

    @Test
    void shouldRegisterToolAnnotationMetadata() {
        // Given
        ContributionMcpMethodRegistry registry = new ContributionMcpMethodRegistry(Set.of(new StatusContribution()));

        // When / Then
        assertThat(registry.listTools())
                .singleElement()
                .satisfies(tool -> {
                    assertThat(tool.name()).isEqualTo("application.status");
                    assertThat(tool.annotations().title()).isEqualTo("Application status");
                    assertThat(tool.annotations().readOnlyHint()).isTrue();
                    assertThat(tool.annotations().destructiveHint()).isFalse();
                    assertThat(tool.annotations().idempotentHint()).isTrue();
                    assertThat(tool.annotations().openWorldHint()).isFalse();
                });
        assertThat(registry.callTool("application.status", Map.of("client", "test"))).isEqualTo(Map.of("client", "test"));
    }

    @Test
    void shouldRejectContradictoryReadOnlyAndDestructiveToolMetadata() {
        assertThatThrownBy(() -> new ContributionMcpMethodRegistry(Set.of(new ContradictoryContribution())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("MCP tool cannot be both read-only and destructive: bad.tool");
    }

    private static final class StatusContribution implements McpEndpointContribution {

        @Override
        public List<McpResourceDescriptor> resources() {
            return List.of(new McpResourceDescriptor(
                    "audatty://application/status",
                    "Application status",
                    "",
                    "application/json"));
        }

        @Override
        public List<McpToolDescriptor> tools() {
            return List.of(new McpToolDescriptor(
                    "application.status",
                    "",
                    Map.of(),
                    new McpToolAnnotations("Application status", true, false, true, false)));
        }

        @Override
        public Object readResource(String uri) {
            return Map.of("state", "running");
        }

        @Override
        public Object callTool(String name, Map<String, Object> arguments) {
            return arguments;
        }
    }

    private static final class ContradictoryContribution implements McpEndpointContribution {

        @Override
        public List<McpResourceDescriptor> resources() {
            return List.of();
        }

        @Override
        public List<McpToolDescriptor> tools() {
            return List.of(new McpToolDescriptor(
                    "bad.tool",
                    "",
                    Map.of(),
                    new McpToolAnnotations("", true, true, false, true)));
        }

        @Override
        public Object readResource(String uri) {
            throw new IllegalArgumentException(uri);
        }

        @Override
        public Object callTool(String name, Map<String, Object> arguments) {
            throw new IllegalArgumentException(name);
        }
    }
}
