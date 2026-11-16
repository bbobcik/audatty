package cz.auderis.audatty.app;

import cz.auderis.audatty.terminal.swing.TerminalPanel;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.MenuSelectionManager;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.ChangeListener;
import java.awt.Component;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.beans.PropertyChangeListener;
import java.util.ArrayList;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/** Adapts AWT keyboard events to gestures scoped to one workspace window. */
final class WindowKeyGestures {
    private WindowKeyGestures() {}

    static void install(JFrame window, Supplier<TerminalPanel> visibleTerminal, Runnable openPalette, IntSupplier interval) {
        var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager();
        var menus = MenuSelectionManager.defaultManager();
        var taps = new DoubleTapGesture(interval);
        var escape = new DeferredEscape(focus, taps, interval);
        Runnable reset = () -> { taps.reset(); escape.discard(); };
        PropertyChangeListener focusChanged = _ -> reset.run();
        ChangeListener menuChanged = _ -> reset.run();
        KeyEventDispatcher dispatcher = event -> {
            var owner = focus.getFocusOwner();
            if (focus.getFocusedWindow() != window || owner == null
                    || SwingUtilities.getWindowAncestor(owner) != window
                    || menus.getSelectedPath().length != 0 || comboPopupOpen(owner) || event.isConsumed()) {
                reset.run();
                return false;
            }
            if (event.getID() == KeyEvent.KEY_TYPED) {
                return event.getKeyChar() == KeyEvent.VK_ESCAPE && escape.pending() && escape.defer(event);
            }
            int key = event.getKeyCode();
            int modifiers = event.getModifiersEx();
            boolean unmodified = key == KeyEvent.VK_SHIFT ? (modifiers & ~InputEvent.SHIFT_DOWN_MASK) == 0 : modifiers == 0;
            var terminal = key == KeyEvent.VK_ESCAPE ? visibleTerminal.get() : null;
            boolean selectionEscape = terminal == owner && terminal.hasSelection() && unmodified;
            if (!selectionEscape) escape.forward();
            if (key == KeyEvent.VK_ESCAPE && (terminal == null || terminal == owner && !selectionEscape)) {
                taps.reset();
                return false;
            }
            boolean recognized = taps.observe(key, event.getKeyLocation(), event.getID() == KeyEvent.KEY_PRESSED,
                    unmodified, System.nanoTime());
            if (selectionEscape) {
                if (!recognized) return escape.defer(event);
                escape.discard();
                terminal.clearSelection();
                return true;
            }
            if (!recognized) return false;
            if (key == KeyEvent.VK_ESCAPE) terminal.requestFocusInWindow();
            else SwingUtilities.invokeLater(() -> {
                if (window.isFocused() && menus.getSelectedPath().length == 0) openPalette.run();
            });
            return true;
        };
        focus.addKeyEventDispatcher(dispatcher);
        focus.addPropertyChangeListener("focusOwner", focusChanged);
        focus.addPropertyChangeListener("focusedWindow", focusChanged);
        menus.addChangeListener(menuChanged);
        window.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) {
                reset.run();
                focus.removeKeyEventDispatcher(dispatcher);
                focus.removePropertyChangeListener("focusOwner", focusChanged);
                focus.removePropertyChangeListener("focusedWindow", focusChanged);
                menus.removeChangeListener(menuChanged);
            }
        });
    }

    /** A lone Escape on a selection is forwarded after the gesture window expires. */
    private static final class DeferredEscape {
        private final KeyboardFocusManager focus;
        private final DoubleTapGesture taps;
        private final IntSupplier interval;
        private final ArrayList<KeyEvent> events = new ArrayList<>();
        private final Timer timer = new Timer(0, _ -> forward());

        DeferredEscape(KeyboardFocusManager focus, DoubleTapGesture taps, IntSupplier interval) {
            this.focus = focus;
            this.taps = taps;
            this.interval = interval;
            timer.setRepeats(false);
        }

        boolean pending() { return !events.isEmpty(); }

        boolean defer(KeyEvent event) {
            if (!pending() || event.getID() == KeyEvent.KEY_RELEASED) {
                timer.setInitialDelay(interval.getAsInt() + 1);
                timer.restart();
            }
            events.add(new KeyEvent(event.getComponent(), event.getID(), event.getWhen(), event.getModifiersEx(),
                    event.getKeyCode(), event.getKeyChar(), event.getKeyLocation()));
            return true;
        }

        void forward() {
            if (!pending()) return;
            var queued = java.util.List.copyOf(events);
            discard();
            taps.reset();
            for (var event : queued) {
                if (focus.getFocusOwner() == event.getComponent()) focus.redispatchEvent(event.getComponent(), event);
            }
        }

        void discard() {
            events.clear();
            timer.stop();
        }
    }

    private static boolean comboPopupOpen(Component owner) {
        for (Component current = owner; current != null; current = current.getParent()) {
            if (current instanceof JComboBox<?> combo && combo.isPopupVisible()) return true;
        }
        return false;
    }
}
