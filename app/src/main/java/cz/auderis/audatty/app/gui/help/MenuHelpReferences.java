package cz.auderis.audatty.app.gui.help;

import cz.auderis.audatty.app.gui.shell.KeyboardShortcuts;
import cz.auderis.audatty.app.gui.shell.MenuCommands;
import cz.auderis.audatty.app.help.HelpReferences;

import javax.swing.JMenuBar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Reads menu paths and shortcuts from the live menu bar. */
public record MenuHelpReferences(JMenuBar menuBar) implements HelpReferences {
    @Override public Optional<List<String>> menuPath(String command) {
        return MenuCommands.find(menuBar, command).map(MenuCommands.Location::path);
    }

    @Override public Optional<String> shortcut(String command) {
        return MenuCommands.find(menuBar, command).map(location -> location.item().getAccelerator()).map(KeyboardShortcuts::text);
    }

    @Override public Map<String, List<Map.Entry<String, String>>> shortcuts() {
        var groups = new LinkedHashMap<String, List<Map.Entry<String, String>>>();
        KeyboardShortcuts.shortcuts(menuBar, MenuCommands::label).forEach((group, entries) -> groups.put(group,
                entries.stream().map(entry -> Map.entry(entry.keys(), entry.command())).toList()));
        return groups;
    }
}
