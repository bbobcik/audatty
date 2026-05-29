package cz.auderis.audatty.app;

import com.google.inject.AbstractModule;
import com.google.inject.multibindings.Multibinder;
import cz.auderis.audatty.mcp.api.McpActiveSessionSource;
import cz.auderis.audatty.mcp.api.McpApplicationStatusSource;
import cz.auderis.audatty.mcp.api.McpCapabilityCoverageSource;
import cz.auderis.audatty.mcp.api.McpConnectionProfileSource;
import cz.auderis.audatty.mcp.api.McpEndpointContribution;

public final class AppMcpModule extends AbstractModule {

    @Override
    protected void configure() {
        bind(McpApplicationStatusSource.class).to(AppMcpApplicationStatusSource.class);
        bind(McpCapabilityCoverageSource.class).to(AppMcpCapabilityCoverageSource.class);
        bind(McpConnectionProfileSource.class).to(AppMcpConnectionProfileSource.class);
        bind(McpActiveSessionSource.class).to(AppMcpSessionRegistry.class);
        Multibinder<McpEndpointContribution> contributions = Multibinder.newSetBinder(binder(), McpEndpointContribution.class);
        contributions.addBinding().to(ApplicationStatusMcpOperations_McpContribution.class);
        contributions.addBinding().to(CapabilityCoverageMcpOperations_McpContribution.class);
        contributions.addBinding().to(ConnectionManagerMcpOperations_McpContribution.class);
        contributions.addBinding().to(ActiveSessionMcpOperations_McpContribution.class);
    }
}
