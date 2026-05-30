package cz.auderis.audatty.mcp.server;

import com.google.inject.AbstractModule;
import com.google.inject.Singleton;
import com.google.inject.multibindings.Multibinder;
import com.google.inject.multibindings.OptionalBinder;
import cz.auderis.audatty.mcp.api.McpAccessControl;
import cz.auderis.audatty.mcp.api.McpApprovalHandler;
import cz.auderis.audatty.mcp.api.McpEndpointContribution;
import cz.auderis.audatty.mcp.api.McpMethodRegistry;
import cz.auderis.audatty.mcp.api.McpProtocolService;
import cz.auderis.audatty.mcp.api.McpRuntime;
import lombok.extern.slf4j.Slf4j;

/**
 * Provides mcp server module behavior for MCP server code.
 */

@Slf4j
public final class McpServerModule extends AbstractModule {

    /**
     * {@inheritDoc}
     */
    @Override
    protected void configure() {
        log.info("Configuring MCP server Guice bindings");
        bind(McpRuntime.class).to(DefaultMcpRuntime.class)
                              .asEagerSingleton();
        bind(McpProtocolService.class).to(DefaultMcpProtocolService.class)
                                      .asEagerSingleton();
        bind(McpMethodRegistry.class).to(ContributionMcpMethodRegistry.class)
                                     .asEagerSingleton();
        bind(DefaultMcpHttpAuthorizationService.class).in(Singleton.class);
        bind(McpHttpAuthorizationService.class).to(DefaultMcpHttpAuthorizationService.class);
        bind(McpAccessControl.class).to(DefaultMcpHttpAuthorizationService.class);
        OptionalBinder.newOptionalBinder(binder(), McpApprovalHandler.class)
                      .setDefault()
                      .to(DenyingMcpApprovalHandler.class);
        Multibinder.newSetBinder(binder(), McpEndpointContribution.class);
        log.info("MCP server Guice bindings configured");
    }
}
