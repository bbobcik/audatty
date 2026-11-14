package cz.auderis.audatty.mcp.server;

import cz.auderis.audatty.mcp.api.McpEndpointContribution;
import cz.auderis.audatty.mcp.api.McpResourceDescriptor;
import cz.auderis.audatty.mcp.api.McpToolAnnotations;
import cz.auderis.audatty.mcp.api.McpToolDescriptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpRequestContext;
import java.util.concurrent.atomic.AtomicInteger;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides contribution mcp method registry test behavior for MCP server code.
 */

class ContributionMcpMethodRegistryTest {

    @ParameterizedTest
    @CsvSource({"true,true,true", "true,false,false", "false,true,false", "false,false,false"})
    void mutationDispatchRequiresAuthenticatedCurrentIdentity(boolean authenticated, boolean current, boolean accepted) {
        var calls = new AtomicInteger();
        var contribution = new McpEndpointContribution() {
            public List<McpResourceDescriptor> resources() { return List.of(); }
            public List<McpToolDescriptor> tools() {
                return List.of(new McpToolDescriptor("fixture.mutate", "", Map.of(),
                        new McpToolAnnotations("Fixture mutation", false, false, false, false)));
            }
            public Object readResource(String uri) { throw new AssertionError(); }
            public Object callTool(String name, Map<String, Object> arguments) { return calls.incrementAndGet(); }
        };
        var registry = new ContributionMcpMethodRegistry(Set.of(contribution));
        var identity = new McpClientIdentity("fixture", authenticated, () -> current);
        if (accepted) {
            assertThat(McpRequestContext.call(identity, () -> registry.callTool("fixture.mutate", Map.of()))).isEqualTo(1);
        } else {
            assertThatThrownBy(() -> McpRequestContext.call(identity, () -> registry.callTool("fixture.mutate", Map.of())))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(calls).hasValue(accepted ? 1 : 0);
    }

    /**
     * Coordinates the should register resources and read them helper behavior for the surrounding workflow.
     */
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

    /**
     * Coordinates the should register tool annotation metadata helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRegisterToolAnnotationMetadata() {
        // Given
        ContributionMcpMethodRegistry registry = new ContributionMcpMethodRegistry(Set.of(new StatusContribution()));

        // When / Then
        assertThat(registry.listTools())
                .singleElement()
                .satisfies(tool -> {
                    assertThat(tool.name()).isEqualTo("application.status");
                    assertThat(tool.annotations()
                                   .title()).isEqualTo("Application status");
                    assertThat(tool.annotations()
                                   .readOnlyHint()).isTrue();
                    assertThat(tool.annotations()
                                   .destructiveHint()).isFalse();
                    assertThat(tool.annotations()
                                   .idempotentHint()).isTrue();
                    assertThat(tool.annotations()
                                   .openWorldHint()).isFalse();
                });
        assertThat(registry.callTool("application.status", Map.of("client", "test"))).isEqualTo(Map.of("client", "test"));
    }

    /**
     * Provides status contribution behavior for MCP server code.
     */
    @Test
    void shouldRejectContradictoryReadOnlyAndDestructiveToolMetadata() {
        assertThatThrownBy(() -> new ContributionMcpMethodRegistry(Set.of(new ContradictoryContribution())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("MCP tool cannot be both read-only and destructive: bad.tool");
    }

    /**
     * Provides status contribution behavior for the surrounding package.
     */
    private static final class StatusContribution implements McpEndpointContribution {

        /**
         * {@inheritDoc}
         */
        @Override
        public List<McpResourceDescriptor> resources() {
            return List.of(new McpResourceDescriptor(
                    "audatty://application/status",
                    "Application status",
                    "",
                    "application/json"));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public List<McpToolDescriptor> tools() {
            return List.of(new McpToolDescriptor(
                    "application.status",
                    "",
                    Map.of(),
                    new McpToolAnnotations("Application status", true, false, true, false)));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Object readResource(String uri) {
            return Map.of("state", "running");
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public Object callTool(String name, Map<String, Object> arguments) {
            return arguments;
        }
    }

    /**
     * Provides contradictory contribution behavior for the surrounding package.
     */
    private static final class ContradictoryContribution implements McpEndpointContribution {

        /**
         * {@inheritDoc}
         */
        @Override
        public List<McpResourceDescriptor> resources() {
            return List.of();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public List<McpToolDescriptor> tools() {
            return List.of(new McpToolDescriptor(
                    "bad.tool",
                    "",
                    Map.of(),
                    new McpToolAnnotations("", true, true, false, true)));
        }

        /**
         * {@inheritDoc}
         */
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
