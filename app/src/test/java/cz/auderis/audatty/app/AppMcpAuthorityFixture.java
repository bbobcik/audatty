package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.McpAccessPreset;

import java.util.Map;

final class AppMcpAuthorityFixture {
    private AppMcpAuthorityFixture() { }

    static void setPreset(AppMcpSessionRegistry registry, McpAccessPreset preset) {
        registry.replaceProfiles(Map.of("profile-1", new AppMcpProfileAuthority.Target("prod.example.test", 22, "ops", preset)));
    }
}
