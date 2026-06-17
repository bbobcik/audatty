package cz.auderis.audatty.terminal.core;

import java.util.List;
import java.util.Optional;

/**
 * Immutable registry of available terminal parser plugins.
 * <p>
 * The registry always contains at least the default VT/xterm parser plugin, so
 * callers can safely select a parser even when configuration is absent,
 * incomplete, or refers to an unknown plugin id.
 */

public record TerminalParserPluginRegistry(List<TerminalParserPlugin> plugins) {

    public TerminalParserPluginRegistry(List<TerminalParserPlugin> plugins) {
        this.plugins = plugins == null || plugins.isEmpty()
                ? List.of(new DefaultTerminalParserPlugin())
                : List.copyOf(plugins);
    }

    /**
     * Creates a registry containing only the built-in default parser plugin.
     */
    public static TerminalParserPluginRegistry defaults() {
        return new TerminalParserPluginRegistry(List.of(new DefaultTerminalParserPlugin()));
    }

    /**
     * Handles the plugins operation.
     */
    @Override
    public List<TerminalParserPlugin> plugins() {
        return plugins;
    }

    /**
     * Selects the preferred plugin id when available, otherwise returns the
     * default plugin.
     */
    public TerminalParserPlugin select(String preferredId) {
        return findById(preferredId).orElseGet(this::defaultPlugin);
    }

    /**
     * Finds a plugin by its stable id.
     */
    public Optional<TerminalParserPlugin> findById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return plugins.stream()
                      .filter(plugin -> id.equals(plugin.id()))
                      .findFirst();
    }

    /**
     * Returns the first plugin in the registry, which is guaranteed to exist.
     */
    public TerminalParserPlugin defaultPlugin() {
        return plugins.getFirst();
    }

}
