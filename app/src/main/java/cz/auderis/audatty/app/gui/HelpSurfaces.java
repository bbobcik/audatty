package cz.auderis.audatty.app.gui;

import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.RootPaneContainer;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Window;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;

/**
 * Names the parts of the user interface that help topics describe.
 * A surface id is usually the id of the menu command that opens the part, and the help catalog binds it to a topic.
 */
public final class HelpSurfaces {
    private static final String REGION = "audatty.help.region";
    private static final String PAGE = "audatty.help.page";
    private static final String HELP = "audatty.help";

    private HelpSurfaces() {}

    /** What the application offers as help. */
    public interface Help {
        /** Opens the topic that describes the component. */
        void open(Component from);

        /** Tells whether a topic is bound to the surface. */
        boolean documents(String surface);
    }

    /** Describes a component and everything inside it, or a whole window when it is the root pane. */
    public static <C extends JComponent> C mark(C component, String surface) {
        component.putClientProperty(REGION, surface);
        return component;
    }

    /** Describes a part that stands for its window while it is shown, such as the selected settings page. */
    public static <C extends JComponent> C page(C component, String surface) {
        component.putClientProperty(PAGE, surface);
        return component;
    }

    /** Describes a window and adds a Help button above its content. Call after the content pane is set. */
    public static void attach(RootPaneContainer window, String surface) {
        if (window.getRootPane().getClientProperty(REGION) != null) return;
        mark(window.getRootPane(), surface);
        Container content = window.getContentPane();
        var framed = new JPanel(new BorderLayout());
        framed.add(buttonRow("insets 4 8 0 8"), BorderLayout.NORTH);
        framed.add(content, BorderLayout.CENTER);
        window.setContentPane(framed);
    }

    /** Adds a Help button to the message of an option dialog. */
    public static Object withHelp(Object message, String surface) {
        if (message instanceof Object[] parts) {
            var all = Arrays.copyOf(parts, parts.length + 1, Object[].class);
            all[parts.length] = row(surface);
            return all;
        }
        if (message instanceof JComponent content) {
            var framed = new JPanel(new BorderLayout(0, 4));
            framed.add(buttonRow("insets 0"), BorderLayout.NORTH);
            framed.add(content, BorderLayout.CENTER);
            return page(framed, surface);
        }
        return new Object[]{message, row(surface)};
    }

    /**
     * Adds a Help button to an error message when a topic explains the recovery for its reason code.
     * The catalog binds such a topic to the surface {@code problem.REASON}.
     */
    public static Object problem(Component owner, Object message, String reason) {
        String surface = "problem." + reason;
        return help(owner).filter(help -> help.documents(surface)).map(_ -> withHelp(message, surface)).orElse(message);
    }

    /** A row with a Help button, to add to a panel. */
    public static JPanel row(String surface) {
        return page(buttonRow("insets 0"), surface);
    }

    /** The button takes no focus, because F1 and Ctrl+Shift+H do the same from the keyboard. */
    public static JButton button() {
        var button = new JButton("Help");
        button.setFocusable(false);
        button.setToolTipText("Help for this window (F1)");
        button.putClientProperty("JButton.buttonType", "borderless");
        button.addActionListener(event -> open(button));
        return button;
    }

    private static JPanel buttonRow(String insets) {
        var row = new JPanel(new MigLayout(insets + ", fillx", "[grow][]"));
        row.add(button(), "cell 1 0");
        return row;
    }

    /** Sets the help for the windows that belong to this root pane's window. */
    public static void install(JRootPane main, Help help) {
        main.putClientProperty(HELP, help);
    }

    /** Opens help for the given component. Does nothing when the application has no help. */
    public static void open(Component from) {
        help(from).ifPresent(help -> help.open(from));
    }

    private static Optional<Help> help(Component from) {
        for (Window window = windowOf(from); window != null; window = window.getOwner()) {
            if (window instanceof RootPaneContainer container
                    && container.getRootPane().getClientProperty(HELP) instanceof Help help) return Optional.of(help);
        }
        for (Window window : Window.getWindows()) {
            if (window.isShowing() && window instanceof RootPaneContainer container
                    && container.getRootPane().getClientProperty(HELP) instanceof Help help) return Optional.of(help);
        }
        return Optional.empty();
    }

    /** The surfaces that describe the component, the most specific first. */
    public static List<String> surfaces(Component from) {
        var found = new LinkedHashSet<String>();
        Window window = windowOf(from);
        JRootPane root = window instanceof RootPaneContainer container ? container.getRootPane() : null;
        for (Component current = from; current != null && current != root && !(current instanceof Window); current = current.getParent()) {
            add(found, current, PAGE);
            add(found, current, REGION);
        }
        if (root != null) {
            var pages = new ArrayList<Page>();
            collectPages(root, 0, pages);
            pages.stream().sorted((first, second) -> Integer.compare(second.depth(), first.depth()))
                    .forEach(page -> found.add(page.surface()));
        }
        for (; window != null; window = window.getOwner()) {
            if (window instanceof RootPaneContainer container) add(found, container.getRootPane(), REGION);
        }
        return List.copyOf(found);
    }

    private record Page(String surface, int depth) {}

    private static void collectPages(Container parent, int depth, List<Page> pages) {
        for (Component child : parent.getComponents()) {
            if (!child.isVisible()) continue;
            if (child instanceof JComponent component && component.getClientProperty(PAGE) instanceof String surface) {
                pages.add(new Page(surface, depth));
            }
            if (child instanceof Container container) collectPages(container, depth + 1, pages);
        }
    }

    private static void add(LinkedHashSet<String> found, Component component, String key) {
        if (component instanceof JComponent part && part.getClientProperty(key) instanceof String surface) found.add(surface);
    }

    private static Window windowOf(Component component) {
        if (component == null) return null;
        return component instanceof Window window ? window : SwingUtilities.getWindowAncestor(component);
    }
}
