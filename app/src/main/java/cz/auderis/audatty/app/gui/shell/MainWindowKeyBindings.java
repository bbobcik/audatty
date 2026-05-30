package cz.auderis.audatty.app.gui.shell;

import javax.swing.Action;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.KeyStroke;
import java.awt.event.InputEvent;

/**
 * Installs the default main-window key map through Swing input and action maps.
 */
public final class MainWindowKeyBindings {

    private MainWindowKeyBindings() {
    }

    /**
     * Installs the default hardcoded key map until key bindings become settings-backed.
     */
    public static void installDefaults(
            JFrame frame,
            MainWindowActionSet actions,
            Action preferencesAction,
            Action focusConnectionTreeAction,
            Action exitAction
    ) {
        final InputMap inputMap = frame.getRootPane()
                                       .getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        final ActionMap actionMap = frame.getRootPane()
                                         .getActionMap();
        bind(inputMap, actionMap, "connection.new", KeyStroke.getKeyStroke('N', InputEvent.CTRL_DOWN_MASK), actions.connect());
        bind(inputMap, actionMap, "connection.disconnect", KeyStroke.getKeyStroke('D', InputEvent.CTRL_DOWN_MASK), actions.disconnect());
        bind(inputMap, actionMap, "connection.reconnect", KeyStroke.getKeyStroke('R', InputEvent.CTRL_DOWN_MASK), actions.reconnect());
        bind(inputMap, actionMap, "session.close", KeyStroke.getKeyStroke('W', InputEvent.CTRL_DOWN_MASK), actions.closeSession());
        bind(inputMap, actionMap, "terminal.copy", KeyStroke.getKeyStroke('C', InputEvent.CTRL_DOWN_MASK), actions.copy());
        bind(inputMap, actionMap, "terminal.paste", KeyStroke.getKeyStroke('V', InputEvent.CTRL_DOWN_MASK), actions.paste());
        bind(inputMap, actionMap, "terminal.special-keys", KeyStroke.getKeyStroke('K', InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK), actions.specialKeyMode());
        bind(inputMap, actionMap, "application.preferences", KeyStroke.getKeyStroke(',', InputEvent.CTRL_DOWN_MASK), preferencesAction);
        bind(inputMap, actionMap, "connection.focus-tree", KeyStroke.getKeyStroke('L', InputEvent.CTRL_DOWN_MASK), focusConnectionTreeAction);
        bind(inputMap, actionMap, "application.exit", KeyStroke.getKeyStroke('Q', InputEvent.CTRL_DOWN_MASK), exitAction);
    }

    private static void bind(InputMap inputMap, ActionMap actionMap, String id, KeyStroke keyStroke, Action action) {
        inputMap.put(keyStroke, id);
        actionMap.put(id, action);
        action.putValue(Action.ACCELERATOR_KEY, keyStroke);
    }
}
