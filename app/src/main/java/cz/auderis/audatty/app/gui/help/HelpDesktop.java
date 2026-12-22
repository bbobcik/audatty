package cz.auderis.audatty.app.gui.help;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.shell.MenuCommands;
import cz.auderis.audatty.app.help.HelpLibrary;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JFrame;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Frame;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.Window;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Opens the single help window of the application, and finds the topic for the part of the interface in use. */
@Slf4j
public final class HelpDesktop implements HelpSurfaces.Help {
    public static final String UNAVAILABLE = "The help content could not be read. Reinstall Audatty to restore it.";

    private final JFrame owner;
    private final Consumer<Window> placement;
    private final KeyEventDispatcher keys = this::dispatch;
    private HelpLibrary library;
    private HelpWindow window;
    private boolean swallowing;

    /** @param placement restores and remembers the window's bounds */
    public HelpDesktop(JFrame owner, Consumer<Window> placement) {
        this.owner = owner;
        this.placement = placement;
        HelpSurfaces.install(owner.getRootPane(), this);
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keys);
        owner.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) {
                KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(keys);
                if (window != null) window.dispose();
            }
        });
    }

    /**
     * F1 asks for help everywhere except in a terminal, where the server receives it.
     * Ctrl+Shift+H asks for help everywhere.
     */
    private boolean dispatch(KeyEvent event) {
        if (event.getID() != KeyEvent.KEY_PRESSED) {
            // The rest of a handled Ctrl+Shift+H must not reach a terminal, where Ctrl+H deletes a character.
            boolean rest = swallowing && (event.getKeyCode() == KeyEvent.VK_H || event.getKeyChar() == '\b');
            if (rest && event.getID() == KeyEvent.KEY_RELEASED) swallowing = false;
            return rest;
        }
        swallowing = false;
        Component source = event.getComponent();
        int modifiers = event.getModifiersEx() & (InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK
                | InputEvent.ALT_DOWN_MASK | InputEvent.META_DOWN_MASK | InputEvent.ALT_GRAPH_DOWN_MASK);
        boolean everywhere = event.getKeyCode() == KeyEvent.VK_H
                && modifiers == (InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
        boolean functionKey = event.getKeyCode() == KeyEvent.VK_F1 && modifiers == 0
                && !(source instanceof TerminalPanel) && SwingUtilities.getAncestorOfClass(TerminalPanel.class, source) == null;
        if (!everywhere && !functionKey || window != null && SwingUtilities.isDescendingFrom(source, window)) return false;
        swallowing = everywhere;
        open(source);
        return true;
    }

    /** Shows the topic for a component, a highlighted menu item first, or the contents when nothing describes it. */
    @Override public void open(Component source) {
        var surfaces = new ArrayList<String>();
        var selected = MenuSelectionManager.defaultManager().getSelectedPath();
        if (selected.length > 0 && selected[selected.length - 1] instanceof JMenuItem item) {
            MenuCommands.id(item).ifPresent(surfaces::add);
            MenuSelectionManager.defaultManager().clearSelectedPath();
        }
        surfaces.addAll(HelpSurfaces.surfaces(source));
        if (!load()) return;
        open(surfaces.stream().flatMap(surface -> library.topicFor(surface).stream()).findFirst().orElse(null));
    }

    @Override public boolean documents(String surface) { return available() && library.topicFor(surface).isPresent(); }

    /** Tells whether the help content can be read, and logs the reason when it cannot. */
    public boolean available() {
        if (library != null) return true;
        try {
            library = HelpLibrary.load();
            return true;
        } catch (IOException failure) {
            OperationDiagnostics.report(log, "Open help", "HELP_CONTENT_UNAVAILABLE", UNAVAILABLE);
            return false;
        }
    }

    private boolean load() {
        if (available()) return true;
        ResizableOptionPane.showMessageDialog(owner, UNAVAILABLE, "Audatty Help", JOptionPane.WARNING_MESSAGE);
        return false;
    }

    /** The topics that match the query, the best first, or all topics in the order of the contents when it is blank. */
    public List<HelpLibrary.Topic> search(String query) {
        if (!available()) return List.of();
        return query.isBlank() ? library.sections().stream().flatMap(section -> section.topics().stream()).toList() : library.search(query);
    }

    public void showContents() { open((String) null); }

    /** Shows a topic, or the contents when {@code topic} is null. */
    public void open(String topic) {
        if (!load()) return;
        if (window == null || !window.isDisplayable()) {
            window = new HelpWindow(library, new MenuHelpReferences(owner.getJMenuBar()));
            window.setIconImages(owner.getIconImages());
            window.open(topic);
            placement.accept(window);
            window.setVisible(true);
            window.focusPage();
        } else {
            window.open(topic);
            window.setExtendedState(window.getExtendedState() & ~Frame.ICONIFIED);
            window.toFront();
        }
    }
}
