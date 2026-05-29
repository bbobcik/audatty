package cz.auderis.audatty.terminal.core;

import java.util.List;
import java.util.Optional;

public final class TerminalParserPluginRegistry {

    private final List<TerminalParserPlugin> plugins;

    public TerminalParserPluginRegistry(List<TerminalParserPlugin> plugins) {
        this.plugins = plugins == null || plugins.isEmpty()
                ? List.of(new DefaultTerminalParserPlugin())
                : List.copyOf(plugins);
    }

    public static TerminalParserPluginRegistry defaults() {
        return new TerminalParserPluginRegistry(List.of(new DefaultTerminalParserPlugin()));
    }

    public List<TerminalParserPlugin> plugins() {
        return plugins;
    }

    public TerminalParserPlugin defaultPlugin() {
        return plugins.getFirst();
    }

    public Optional<TerminalParserPlugin> findById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return plugins.stream()
                .filter(plugin -> id.equals(plugin.id()))
                .findFirst();
    }

    public TerminalParserPlugin select(String preferredId) {
        return findById(preferredId).orElseGet(this::defaultPlugin);
    }

}
