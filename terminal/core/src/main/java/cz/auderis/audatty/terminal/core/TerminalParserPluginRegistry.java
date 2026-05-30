package cz.auderis.audatty.terminal.core;

import java.util.List;
import java.util.Optional;

/**
 * Provides terminal parser plugin registry behavior for terminal core code.
 */

public record TerminalParserPluginRegistry(List<TerminalParserPlugin> plugins) {

    public TerminalParserPluginRegistry(List<TerminalParserPlugin> plugins) {
        this.plugins = plugins == null || plugins.isEmpty()
                ? List.of(new DefaultTerminalParserPlugin())
                : List.copyOf(plugins);
    }

    /**
     * Handles the defaults operation.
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
     * Selects the select target.
     */
    public TerminalParserPlugin select(String preferredId) {
        return findById(preferredId).orElseGet(this::defaultPlugin);
    }

    /**
     * Handles the find by id operation.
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
     * Handles the default plugin operation.
     */
    public TerminalParserPlugin defaultPlugin() {
        return plugins.getFirst();
    }

}
