package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.settings.McpAccessPreset;
import cz.auderis.audatty.mcp.api.McpClientIdentity;

import java.util.Map;

public final class AppMcpAuthorityFixture {
    private static final Map<String, McpClientIdentity> CLIENTS = Map.of(
            "agent-a", new McpClientIdentity("agent-a", true, () -> true),
            "agent-b", new McpClientIdentity("agent-b", true, () -> true));

    public static McpClientIdentity client(String id) { return CLIENTS.get(id); }
    private AppMcpAuthorityFixture() { }

    public static void setPreset(AppMcpSessionRegistry registry, McpAccessPreset preset) {
        registry.replaceProfiles(Map.of("profile-1", new AppMcpProfileAuthority.Target("prod.example.test", 22, "ops", preset)));
    }

    public static void register(AppMcpSessionRegistry registry) {
        registry.register("session-1", "profile-1", "prod", "prod.example.test", 22, "ops");
    }
}
