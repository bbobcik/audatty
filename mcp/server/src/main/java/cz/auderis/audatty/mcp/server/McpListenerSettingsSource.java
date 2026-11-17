package cz.auderis.audatty.mcp.server;

import cz.auderis.audatty.settings.McpSettings;

import java.io.IOException;

/** Loads the configuration for a listener run. */
@FunctionalInterface
public interface McpListenerSettingsSource {
    McpSettings load() throws IOException;
}
