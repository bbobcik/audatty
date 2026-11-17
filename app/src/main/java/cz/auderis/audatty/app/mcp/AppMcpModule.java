package cz.auderis.audatty.app.mcp;

import com.google.inject.AbstractModule;
import com.google.inject.Provides;
import com.google.inject.multibindings.Multibinder;
import cz.auderis.audatty.mcp.api.McpActiveSessionSource;
import cz.auderis.audatty.mcp.api.McpApplicationStatusSource;
import cz.auderis.audatty.mcp.api.McpCapabilityCoverageSource;
import cz.auderis.audatty.mcp.api.McpConnectionProfileSource;
import cz.auderis.audatty.mcp.api.McpEndpointContribution;
import cz.auderis.audatty.mcp.server.McpListenerSettingsSource;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.McpTokenVerifierStore;
import lombok.extern.slf4j.Slf4j;

/**
 * Provides app mcp module behavior for desktop application code.
 */

@Slf4j
public final class AppMcpModule extends AbstractModule {

    @Provides
    McpListenerSettingsSource listenerSettingsSource(ApplicationSettingsStore store) {
        return () -> store.load().mcpSettings();
    }

    @Provides
    McpTokenVerifierStore tokenVerifierStore(ApplicationSettingsStore store) {
        return store.mcpTokenVerifierStore();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void configure() {
        log.info("Configuring application MCP Guice bindings");
        bind(McpApplicationStatusSource.class).to(AppMcpApplicationStatusSource.class);
        bind(McpCapabilityCoverageSource.class).to(AppMcpCapabilityCoverageSource.class);
        bind(McpConnectionProfileSource.class).to(AppMcpConnectionProfileSource.class);
        bind(McpActiveSessionSource.class).to(AppMcpSessionRegistry.class);
        bind(ProbeEvidenceSource.class).to(ProbeMcpOperations.class);
        Multibinder<McpEndpointContribution> contributions = Multibinder.newSetBinder(binder(), McpEndpointContribution.class);
        contributions.addBinding()
                     .to(ApplicationStatusMcpOperations_McpContribution.class);
        contributions.addBinding()
                     .to(CapabilityCoverageMcpOperations_McpContribution.class);
        contributions.addBinding()
                     .to(ConnectionManagerMcpOperations_McpContribution.class);
        contributions.addBinding()
                     .to(ActiveSessionMcpOperations_McpContribution.class);
        contributions.addBinding()
                     .to(TerminalControlMcpOperations_McpContribution.class);
        contributions.addBinding()
                     .to(DiagnosticsMcpOperations_McpContribution.class);
        contributions.addBinding()
                     .to(ProbeMcpOperations_McpContribution.class);
        contributions.addBinding().to(DevJobMcpOperations_McpContribution.class);
        contributions.addBinding().to(WatchMcpOperations_McpContribution.class);
        contributions.addBinding().to(IncidentHandoffMcpOperations_McpContribution.class);
        contributions.addBinding().to(SftpMcpOperations_McpContribution.class);
        log.info("Application MCP Guice bindings configured contributionCount=11");
    }
}
