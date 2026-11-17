package cz.auderis.audatty.app;

import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.Key;
import com.google.inject.TypeLiteral;
import cz.auderis.audatty.mcp.api.McpEndpointContribution;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import java.util.Set;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides audatty module test behavior for desktop application code.
 */

class AudattyModuleTest {

    @Test
    void registersAllApplicationMcpContributionsAndSharesTheRegistry() {
        Injector injector = Guice.createInjector(new AudattyModule());
        var contributions = injector.getInstance(Key.get(new TypeLiteral<Set<McpEndpointContribution>>() {}));
        assertThat(contributions).extracting(value -> value.getClass().getSimpleName()).containsExactlyInAnyOrder(
                "ApplicationStatusMcpOperations_McpContribution", "CapabilityCoverageMcpOperations_McpContribution",
                "ConnectionManagerMcpOperations_McpContribution", "ActiveSessionMcpOperations_McpContribution",
                "TerminalControlMcpOperations_McpContribution", "DiagnosticsMcpOperations_McpContribution",
                "ProbeMcpOperations_McpContribution", "DevJobMcpOperations_McpContribution",
                "WatchMcpOperations_McpContribution", "IncidentHandoffMcpOperations_McpContribution",
                "SftpMcpOperations_McpContribution");
        assertThat(injector.getInstance(AppMcpSessionRegistry.class))
                .isSameAs(injector.getInstance(cz.auderis.audatty.mcp.api.McpActiveSessionSource.class));
    }

    /**
     * Coordinates the should share single terminal panel instance across application helper behavior for the surrounding workflow.
     */
    @Test
    void shouldShareSingleTerminalPanelInstanceAcrossApplication() {
        // Given
        Injector injector = Guice.createInjector(new AudattyModule());

        // When
        TerminalPanel first = injector.getInstance(TerminalPanel.class);
        TerminalPanel second = injector.getInstance(TerminalPanel.class);

        // Then
        assertThat(second).isSameAs(first);
    }
}
