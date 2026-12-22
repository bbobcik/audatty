package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import net.miginfocom.swing.MigLayout;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Lists the shortcuts of the current menus, followed by keys that have no menu command. */
public final class KeyboardShortcuts {
    private static final int MAX_HEIGHT = 520;

    public record Shortcut(String keys, String command) {}

    private KeyboardShortcuts() {}

    public static void show(JFrame frame) {
        var panel = new JPanel(new MigLayout("insets 4 8 4 16, wrap 2", "[]24[]"));
        shortcuts(frame.getJMenuBar()).forEach((group, entries) -> {
            var heading = new JLabel(group);
            heading.setFont(heading.getFont().deriveFont(Font.BOLD));
            panel.add(heading, "span 2, gaptop 8");
            for (var entry : entries) {
                var command = new JLabel();
                command.putClientProperty("html.disable", true);
                command.setText(entry.command());
                panel.add(new JLabel(entry.keys()));
                panel.add(command);
            }
        });
        var scroll = new JScrollPane(panel, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(null);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        var size = scroll.getPreferredSize();
        scroll.setPreferredSize(new Dimension(size.width + scroll.getVerticalScrollBar().getPreferredSize().width, Math.min(size.height, MAX_HEIGHT)));
        Object[] options = {"Close"};
        ResizableOptionPane.showOptionDialog(frame, HelpSurfaces.withHelp(scroll, "help.shortcuts"), "Keyboard Shortcuts", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
    }

    public static Map<String, List<Shortcut>> shortcuts(JMenuBar menuBar) {
        return shortcuts(menuBar, JMenuItem::getText);
    }

    public static Map<String, List<Shortcut>> shortcuts(JMenuBar menuBar, Function<JMenuItem, String> label) {
        var groups = new LinkedHashMap<String, List<Shortcut>>();
        var menus = new ArrayList<Shortcut>();
        for (int index = 0; index < menuBar.getMenuCount(); index++) {
            var menu = menuBar.getMenu(index);
            var entries = new ArrayList<Shortcut>();
            collect(menu, entries, label);
            if (!entries.isEmpty()) groups.put(menu.getText(), entries);
            if (menu.getMnemonic() != 0) {
                menus.add(new Shortcut("Alt+" + KeyEvent.getKeyText(menu.getMnemonic()), menu.getText() + " menu"));
            }
        }
        groups.put("Menus", menus);
        groups.put("Navigation", List.of(
                new Shortcut("Enter", "Open the focused tree row"),
                new Shortcut("Shift+F10", "Show actions for the focused row"),
                new Shortcut("Esc, Esc", "Focus the visible terminal"),
                new Shortcut("Shift, Shift", "Omni-command")));
        return groups;
    }

    private static void collect(JMenu menu, List<Shortcut> entries, Function<JMenuItem, String> label) {
        for (var component : menu.getMenuComponents()) {
            if (component instanceof JMenu child) {
                collect(child, entries, label);
            } else if (component instanceof JMenuItem item && item.getAccelerator() != null) {
                entries.add(new Shortcut(text(item.getAccelerator()), label.apply(item)));
            }
        }
    }

    public static String text(KeyStroke stroke) {
        String key = stroke.getKeyCode() == KeyEvent.VK_COMMA ? "," : KeyEvent.getKeyText(stroke.getKeyCode());
        String modifiers = InputEvent.getModifiersExText(stroke.getModifiers()
                & (InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK));
        return modifiers.isEmpty() ? key : modifiers + "+" + key;
    }
}
