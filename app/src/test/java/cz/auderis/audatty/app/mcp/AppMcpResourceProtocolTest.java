package cz.auderis.audatty.app.mcp;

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
import cz.auderis.audatty.settings.McpAccessPreset;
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

/**
 * Provides app mcp resource protocol test behavior for desktop application code.
 */

class AppMcpResourceProtocolTest {

    private final DefaultMcpProtocolService service = new DefaultMcpProtocolService(
            new ContributionMcpMethodRegistry(contributions()),
            new SettingsJsonMapper().objectMapper());

    /**
     * Coordinates the contributions helper behavior for the surrounding workflow.
     */
    private static Set<McpEndpointContribution> contributions() {
        AppMcpSessionRegistry sessionRegistry = new AppMcpSessionRegistry();
        return Set.of(
                new ApplicationStatusMcpOperations_McpContribution(new ApplicationStatusMcpOperations(new FakeApplicationStatusSource())),
                new CapabilityCoverageMcpOperations_McpContribution(new CapabilityCoverageMcpOperations(new FakeCapabilityCoverageSource())),
                new ConnectionManagerMcpOperations_McpContribution(new ConnectionManagerMcpOperations(new FakeConnectionProfileSource())),
                new ActiveSessionMcpOperations_McpContribution(new ActiveSessionMcpOperations(new FakeActiveSessionSource())),
                new DiagnosticsMcpOperations_McpContribution(new DiagnosticsMcpOperations(sessionRegistry, () -> false)));
    }

    /**
     * Coordinates the should return text content for advertised app resources helper behavior for the surrounding workflow.
     */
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

    /**
     * Coordinates the should call terminal control tool with arguments helper behavior for the surrounding workflow.
     */
    @Test
    void shouldCallTerminalControlToolWithArguments() {
        // Given
        AppMcpSessionRegistry sessionRegistry = new AppMcpSessionRegistry(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC));
        AppMcpAuthorityFixture.setPreset(sessionRegistry, McpAccessPreset.CONTROL_AND_PROBES);
        sessionRegistry.register("session-1", "profile-1", "prod", "prod.example.test", 22, "ops");
        DefaultMcpProtocolService service = new DefaultMcpProtocolService(
                new ContributionMcpMethodRegistry(Set.of(new TerminalControlMcpOperations_McpContribution(
                        new TerminalControlMcpOperations(sessionRegistry)))),
                new SettingsJsonMapper().objectMapper());

        // When
        Object response = cz.auderis.audatty.mcp.api.McpRequestContext.call(AppMcpAuthorityFixture.client("agent-a"),
                () -> service.handle(Map.of(
                        "jsonrpc", "2.0",
                        "id", 1,
                        "method", "tools/call",
                        "params", Map.of(
                                "name", "sessions.control_grant.request",
                                "arguments", Map.of(
                                        "sessionId", "session-1",
                                        "clientId", "ignored-caller-label")))));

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

    /**
     * Coordinates the should advertise argument schema for terminal control tools helper behavior for the surrounding workflow.
     */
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
                .filteredOn(tool -> tool.get("name")
                                        .equals("sessions.control_grant.request"))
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

    /**
     * Provides fake application status source behavior for desktop application code.
     */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> toolList(Object response) {
        Map<String, Object> root = (Map<String, Object>) response;
        Map<String, Object> result = (Map<String, Object>) root.get("result");
        return (List<Map<String, Object>>) result.get("tools");
    }

    /**
     * Coordinates the should advertise argument schema for semantic tools helper behavior for the surrounding workflow.
     */
    @Test
    void shouldAdvertiseArgumentSchemaForSemanticTools() {
        // Given
        AppMcpSessionRegistry sessionRegistry = new AppMcpSessionRegistry(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC));
        DefaultMcpProtocolService service = new DefaultMcpProtocolService(
                new ContributionMcpMethodRegistry(Set.of(new DiagnosticsMcpOperations_McpContribution(
                        new DiagnosticsMcpOperations(sessionRegistry, () -> false)))),
                new SettingsJsonMapper().objectMapper());

        // When
        Object response = service.handle(Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "tools/list"));

        // Then
        assertThat(toolList(response))
                .filteredOn(tool -> tool.get("name")
                                        .equals("sessions.semantic.get"))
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

    /**
     * Coordinates the should call session diagnostics tool with arguments helper behavior for the surrounding workflow.
     */
    @Test
    void shouldCallSessionDiagnosticsToolWithArguments() {
        // Given
        AppMcpSessionRegistry sessionRegistry = new AppMcpSessionRegistry(
                Clock.fixed(Instant.parse("2026-05-29T12:00:00Z"), ZoneOffset.UTC));
        AppMcpAuthorityFixture.setPreset(sessionRegistry, McpAccessPreset.READ_ONLY);
        sessionRegistry.register("session-1", "profile-1", "prod", "prod.example.test", 22, "ops");
        DefaultMcpProtocolService service = new DefaultMcpProtocolService(
                new ContributionMcpMethodRegistry(Set.of(new DiagnosticsMcpOperations_McpContribution(
                        new DiagnosticsMcpOperations(sessionRegistry, () -> false)))),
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

    @Test
    void exposesOnlyFixedRouteFactsToCurrentlyVisibleClients() {
        var now = Instant.parse("2026-05-29T12:00:00Z");
        var clock = Clock.fixed(now, ZoneOffset.UTC);
        var registry = new AppMcpSessionRegistry(clock);
        AppMcpAuthorityFixture.setPreset(registry, McpAccessPreset.READ_ONLY);
        registry.register("session-1", "profile-1", "prod", "prod.example.test", 22, "ops");
        var model = new cz.auderis.audatty.app.semantic.DefaultSessionSemanticModel(clock, 20);
        model.recordIdentity(new cz.auderis.audatty.app.semantic.SessionIdentity(
                "session-1", "profile-1", "prod", "prod.example.test", 22, "ops"));
        model.recordConnectionStep("ROUTE_HOST_KEY_2", "FAILED", "ssh-session", "synthetic credential");
        model.recordConnectionStep("ROUTE_HOST_KEY_1", "FAILED", "terminal-panel", "wrong source");
        model.recordConnectionStep("ROUTE_OTHER_3", "FAILED", "ssh-session", "wrong stage");
        model.recordConnectionStep("ROUTE_HOST_KEY_10", "FAILED", "ssh-session", "wrong hop");
        registry.updateSemanticStateSource("session-1", model);
        var service = new DefaultMcpProtocolService(new ContributionMcpMethodRegistry(Set.of(
                new DiagnosticsMcpOperations_McpContribution(new DiagnosticsMcpOperations(registry, () -> false)))),
                new SettingsJsonMapper().objectMapper());
        var request = Map.of("jsonrpc", "2.0", "id", 1, "method", "tools/call", "params", Map.of(
                "name", "diagnostics.connection.read", "arguments", Map.of("sessionId", "session-1")));
        assertThat(service.handle(request).toString()).contains("\"stage\":\"HOST_KEY\"", "\"hop\":2", now.toString())
                .doesNotContain("synthetic credential", "wrong source", "wrong stage", "wrong hop", "\"hop\":1");
        AppMcpAuthorityFixture.setPreset(registry, McpAccessPreset.OFF);
        assertThat(service.handle(request).toString()).contains("\"recentRouteSteps\":[]").doesNotContain("HOST_KEY", "prod.example.test");
    }

    /**
     * Provides fake application status source behavior for the surrounding package.
     */
    private static final class FakeApplicationStatusSource implements McpApplicationStatusSource {

        /**
         * {@inheritDoc}
         */
        @Override
        public McpApplicationStatus applicationStatus() {

            /**
             * Provides fake capability coverage source behavior for desktop application code.
             */
            return new McpApplicationStatus("Audatty", "test", McpRuntimeState.RUNNING);
        }
    }

    /**
     * Provides fake capability coverage source behavior for the surrounding package.
     */
    private static final class FakeCapabilityCoverageSource implements McpCapabilityCoverageSource {

        /**
         * {@inheritDoc}
         */
        @Override
        public List<McpCapabilityCoverage> listCapabilities() {
            return List.of(new McpCapabilityCoverage("APP-STATUS", "Application status", "application", "COVERED", "READ_ONLY", "test"));
        }
    }

    /**
     * Provides fake connection profile source behavior for the surrounding package.
     */
    private static final class FakeConnectionProfileSource implements McpConnectionProfileSource {

        /**
         * {@inheritDoc}
         */
        @Override
        public List<McpConnectionProfileSummary> listConnectionProfiles() {
            return List.of(new McpConnectionProfileSummary("server-1", "prod", "prod.example.test", 22, "ops", "PUBLIC_KEY_FILE"));
        }
    }

    /**
     * Provides fake active session source behavior for the surrounding package.
     */
    private static final class FakeActiveSessionSource implements McpActiveSessionSource {

        /**
         * {@inheritDoc}
         */
        @Override
        public List<McpActiveSessionSummary> listActiveSessions() {
            return List.of();
        }
    }

}
