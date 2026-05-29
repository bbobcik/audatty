package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpActiveSessionSource;
import cz.auderis.audatty.mcp.api.McpActiveSessionSummary;
import cz.auderis.audatty.mcp.api.McpApplicationStatus;
import cz.auderis.audatty.mcp.api.McpApplicationStatusSource;
import cz.auderis.audatty.mcp.api.McpCapabilityCoverage;
import cz.auderis.audatty.mcp.api.McpCapabilityCoverageSource;
import cz.auderis.audatty.mcp.api.McpConnectionProfileSource;
import cz.auderis.audatty.mcp.api.McpConnectionProfileSummary;
import cz.auderis.audatty.mcp.api.McpEndpointContribution;
import cz.auderis.audatty.mcp.api.McpRuntimeState;
import cz.auderis.audatty.mcp.server.ContributionMcpMethodRegistry;
import cz.auderis.audatty.mcp.server.DefaultMcpProtocolService;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.assertj.core.api.InstanceOfAssertFactories.MAP;

class AppMcpResourceProtocolTest {

    private final DefaultMcpProtocolService service = new DefaultMcpProtocolService(
            new ContributionMcpMethodRegistry(contributions()),
            new SettingsJsonMapper().objectMapper());

    @ParameterizedTest
    @ValueSource(strings = {
            "audatty://application/status",
            "audatty://capabilities/mcp-coverage",
            "audatty://connection-manager/profiles",
            "audatty://sessions/active",
            "audatty://logs/internal",
            "audatty://presentation/status"
    })
    void shouldReturnTextContentForAdvertisedAppResources(String uri) {
        // When
        Object response = service.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "resources/read",
                "params", Map.of("uri", uri)));

        // Then
        assertThat(response)
                .asInstanceOf(MAP)
                .extractingByKey("result")
                .asInstanceOf(MAP)
                .extractingByKey("contents")
                .asInstanceOf(LIST)
                .singleElement()
                .asInstanceOf(MAP)
                .satisfies(content -> {
                    assertThat(content).containsEntry("uri", uri);
                    assertThat(content).containsEntry("mimeType", "application/json");
                    assertThat(content).extractingByKey("text")
                            .asString()
                            .isNotBlank();
                });
    }

    @Test
    void shouldCallTerminalControlToolWithArguments() {
        // Given
        AppMcpSessionRegistry sessionRegistry = new AppMcpSessionRegistry(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC));
        sessionRegistry.register("session-1", "profile-1", "prod", "prod.example.test", 22, "ops", true);
        DefaultMcpProtocolService service = new DefaultMcpProtocolService(
                new ContributionMcpMethodRegistry(Set.of(new TerminalControlMcpOperations_McpContribution(
                        new TerminalControlMcpOperations(sessionRegistry)))),
                new SettingsJsonMapper().objectMapper());

        // When
        Object response = service.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "tools/call",
                "params", Map.of(
                        "name", "sessions.control_grant.request",
                        "arguments", Map.of(
                                "sessionId", "session-1",
                                "clientId", "agent-a"))));

        // Then
        assertThat(response)
                .asInstanceOf(MAP)
                .extractingByKey("result")
                .asInstanceOf(MAP)
                .extractingByKey("content")
                .asInstanceOf(LIST)
                .singleElement()
                .asInstanceOf(MAP)
                .extractingByKey("text")
                .asString()
                .contains("\"granted\":true")
                .contains("\"clientId\":\"agent-a\"");
    }

    @Test
    void shouldAdvertiseArgumentSchemaForTerminalControlTools() {
        // Given
        AppMcpSessionRegistry sessionRegistry = new AppMcpSessionRegistry(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC));
        DefaultMcpProtocolService service = new DefaultMcpProtocolService(
                new ContributionMcpMethodRegistry(Set.of(new TerminalControlMcpOperations_McpContribution(
                        new TerminalControlMcpOperations(sessionRegistry)))),
                new SettingsJsonMapper().objectMapper());

        // When
        Object response = service.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "tools/list"));

        // Then
        assertThat(toolList(response))
                .filteredOn(tool -> tool.get("name").equals("sessions.control_grant.request"))
                .singleElement()
                .asInstanceOf(MAP)
                .extractingByKey("inputSchema")
                .asInstanceOf(MAP)
                .satisfies(schema -> {
                    assertThat(schema).containsEntry("type", "object");
                    assertThat(schema).extractingByKey("required")
                            .asInstanceOf(LIST)
                            .containsExactly("sessionId");
                    assertThat(schema).extractingByKey("properties")
                            .asInstanceOf(MAP)
                            .containsKeys("sessionId", "clientId");
                });
    }

    @Test
    void shouldAdvertiseArgumentSchemaForSemanticTools() {
        // Given
        AppMcpSessionRegistry sessionRegistry = new AppMcpSessionRegistry(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC));
        DefaultMcpProtocolService service = new DefaultMcpProtocolService(
                new ContributionMcpMethodRegistry(Set.of(new DiagnosticsMcpOperations_McpContribution(
                        new DiagnosticsMcpOperations(sessionRegistry)))),
                new SettingsJsonMapper().objectMapper());

        // When
        Object response = service.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "tools/list"));

        // Then
        assertThat(toolList(response))
                .filteredOn(tool -> tool.get("name").equals("sessions.semantic.get"))
                .singleElement()
                .asInstanceOf(MAP)
                .extractingByKey("inputSchema")
                .asInstanceOf(MAP)
                .satisfies(schema -> {
                    assertThat(schema).extractingByKey("required")
                            .asInstanceOf(LIST)
                            .containsExactly("sessionId");
                    assertThat(schema).extractingByKey("properties")
                            .asInstanceOf(MAP)
                            .containsKeys("sessionId");
                });
    }

    @Test
    void shouldCallSessionDiagnosticsToolWithArguments() {
        // Given
        AppMcpSessionRegistry sessionRegistry = new AppMcpSessionRegistry(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC));
        sessionRegistry.register("session-1", "profile-1", "prod", "prod.example.test", 22, "ops", true);
        DefaultMcpProtocolService service = new DefaultMcpProtocolService(
                new ContributionMcpMethodRegistry(Set.of(new DiagnosticsMcpOperations_McpContribution(
                        new DiagnosticsMcpOperations(sessionRegistry)))),
                new SettingsJsonMapper().objectMapper());

        // When
        Object response = service.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "tools/call",
                "params", Map.of(
                        "name", "diagnostics.connection.read",
                        "arguments", Map.of("sessionId", "session-1"))));

        // Then
        assertThat(response)
                .asInstanceOf(MAP)
                .extractingByKey("result")
                .asInstanceOf(MAP)
                .extractingByKey("content")
                .asInstanceOf(LIST)
                .singleElement()
                .asInstanceOf(MAP)
                .extractingByKey("text")
                .asString()
                .contains("\"sessionId\":\"session-1\"");
    }

    private static Set<McpEndpointContribution> contributions() {
        AppMcpSessionRegistry sessionRegistry = new AppMcpSessionRegistry();
        return Set.of(
                new ApplicationStatusMcpOperations_McpContribution(new ApplicationStatusMcpOperations(new FakeApplicationStatusSource())),
                new CapabilityCoverageMcpOperations_McpContribution(new CapabilityCoverageMcpOperations(new FakeCapabilityCoverageSource())),
                new ConnectionManagerMcpOperations_McpContribution(new ConnectionManagerMcpOperations(new FakeConnectionProfileSource())),
                new ActiveSessionMcpOperations_McpContribution(new ActiveSessionMcpOperations(new FakeActiveSessionSource())),
                new DiagnosticsMcpOperations_McpContribution(new DiagnosticsMcpOperations(sessionRegistry)));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> toolList(Object response) {
        Map<String, Object> root = (Map<String, Object>) response;
        Map<String, Object> result = (Map<String, Object>) root.get("result");
        return (List<Map<String, Object>>) result.get("tools");
    }

    private static final class FakeApplicationStatusSource implements McpApplicationStatusSource {

        @Override
        public McpApplicationStatus applicationStatus() {
            return new McpApplicationStatus("Audatty", "test", McpRuntimeState.RUNNING);
        }
    }

    private static final class FakeCapabilityCoverageSource implements McpCapabilityCoverageSource {

        @Override
        public List<McpCapabilityCoverage> listCapabilities() {
            return List.of(new McpCapabilityCoverage("APP-STATUS", "Application status", "application", "COVERED", "READ_ONLY", "test"));
        }
    }

    private static final class FakeConnectionProfileSource implements McpConnectionProfileSource {

        @Override
        public List<McpConnectionProfileSummary> listConnectionProfiles() {
            return List.of(new McpConnectionProfileSummary("server-1", "prod", "prod.example.test", 22, "ops", "PUBLIC_KEY_FILE"));
        }
    }

    private static final class FakeActiveSessionSource implements McpActiveSessionSource {

        @Override
        public List<McpActiveSessionSummary> listActiveSessions() {
            return List.of();
        }
    }

}
