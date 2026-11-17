package cz.auderis.audatty.mcp.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpProtocolService;
import cz.auderis.audatty.mcp.api.McpRuntime;
import cz.auderis.audatty.settings.ApplicationSettingsStore;

import java.util.function.Function;

public final class SyntheticMcpRuntime {
    private SyntheticMcpRuntime() {}

    public static McpRuntime withPrincipals(ApplicationSettingsStore settings, McpProtocolService protocol,
                                            Function<String, McpClientIdentity> principals) {
        return new DefaultMcpRuntime(() -> settings.load().mcpSettings(), settings.mcpTokenVerifierStore(), protocol,
                (exchange, config, verifier, initialize) ->
                        principals.apply(exchange.getRequestHeaders().getFirst(config.accessTokenHttpHeader())),
                new ObjectMapper());
    }
}
