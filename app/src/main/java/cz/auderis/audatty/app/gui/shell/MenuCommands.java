package cz.auderis.audatty.app.gui.shell;

import javax.swing.Action;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Stable command ids on menu actions, so that help can name a command whose label changes with the session. */
public final class MenuCommands {
    private static final String ID = "audatty.commandId";
    private static final String LABEL = "audatty.commandLabel";

    private MenuCommands() {}

    /** Gives the action its id unless it has one, and keeps its present name as the label that help shows. */
    public static Action identify(Action action, String id) {
        if (action.getValue(ID) == null) {
            action.putValue(ID, id);
            action.putValue(LABEL, action.getValue(Action.NAME));
        }
        return action;
    }

    /** The id of the item's command. */
    public static Optional<String> id(JMenuItem item) {
        if (item instanceof JMenu menu && menu.getClientProperty(ID) instanceof String id) return Optional.of(id);
        return item.getAction() != null && item.getAction().getValue(ID) instanceof String id ? Optional.of(id) : Optional.empty();
    }

    /** Gives a submenu that has no action its id. */
    static void identify(JMenu menu, String id) {
        menu.putClientProperty(ID, id);
    }

    /** The label without any session name, or the item's text when its action has no id. */
    public static String label(JMenuItem item) {
        return item.getAction() != null && item.getAction().getValue(LABEL) instanceof String label ? label : item.getText();
    }

    /** The labels from the menu to the command, followed by the command's item. */
    public record Location(List<String> path, JMenuItem item) {}

    public static Optional<Location> find(JMenuBar menuBar, String id) {
        for (int index = 0; index < menuBar.getMenuCount(); index++) {
            var found = find(menuBar.getMenu(index), List.of(), id);
            if (found.isPresent()) return found;
        }
        return Optional.empty();
    }

    private static Optional<Location> find(JMenu menu, List<String> parents, String id) {
        var path = Stream.concat(parents.stream(), Stream.of(menu.getText())).toList();
        for (var component : menu.getMenuComponents()) {
            if (component instanceof JMenu child) {
                var found = find(child, path, id);
                if (found.isPresent()) return found;
            } else if (component instanceof JMenuItem item && item.getAction() != null && id.equals(item.getAction().getValue(ID))) {
                return Optional.of(new Location(Stream.concat(path.stream(), Stream.of(label(item))).toList(), item));
            }
        }
        return Optional.empty();
    }
}
