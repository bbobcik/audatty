package cz.auderis.audatty.app.gui.shell;

import javax.swing.Action;
import javax.swing.ActionMap;
import javax.swing.InputMap;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.KeyStroke;
import javax.swing.RootPaneContainer;
import java.awt.event.InputEvent;

/**
 * Installs the default main-window key map through Swing input and action maps.
 */
public final class MainWindowKeyBindings {

    /**
     * Modifier set for window accelerators whose plain Ctrl form is a terminal
     * control character (for example Ctrl+C, Ctrl+D, Ctrl+W) and must reach the
     * remote shell when a terminal has focus.
     */
    private static final int TERMINAL_SAFE_MASK = InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK;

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
        bind(inputMap, actionMap, "connection.new", KeyStroke.getKeyStroke('N', TERMINAL_SAFE_MASK), actions.connect());
        bind(inputMap, actionMap, "connection.disconnect", KeyStroke.getKeyStroke('D', TERMINAL_SAFE_MASK), actions.disconnect());
        bind(inputMap, actionMap, "connection.reconnect", KeyStroke.getKeyStroke('R', TERMINAL_SAFE_MASK), actions.reconnect());
        bind(inputMap, actionMap, "session.close", KeyStroke.getKeyStroke('W', TERMINAL_SAFE_MASK), actions.closeSession());
        bindWorkspaceCommand(frame, "session.sftp", 'S', actions.sftp());
        bindWorkspaceCommand(frame, "session.editor", 'E', actions.commandEditor());
        bindWorkspaceCommand(frame, "session.inputSequences", 'U', actions.inputSequences());
        bindWorkspaceCommand(frame, "session.inspector", 'I', actions.sessionDiagnostics());
        bindWorkspaceCommand(frame, "session.window", 'B', actions.detachSession());
        bind(inputMap, actionMap, "terminal.copy", KeyStroke.getKeyStroke('C', TERMINAL_SAFE_MASK), actions.copy());
        bind(inputMap, actionMap, "terminal.paste", KeyStroke.getKeyStroke('V', TERMINAL_SAFE_MASK), actions.paste());
        bind(inputMap, actionMap, "terminal.special-keys", KeyStroke.getKeyStroke('K', InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK), actions.specialKeyMode());
        bind(inputMap, actionMap, "application.preferences", KeyStroke.getKeyStroke(',', InputEvent.CTRL_DOWN_MASK), preferencesAction);
        bindWorkspaceCommand(frame, "connection.focus-tree", 'L', focusConnectionTreeAction);
        bind(inputMap, actionMap, "application.exit", KeyStroke.getKeyStroke('Q', TERMINAL_SAFE_MASK), exitAction);
    }

    public static void bindWorkspaceCommand(RootPaneContainer window, String actionId, int keyCode, Action action) {
        var root = window.getRootPane();
        bind(root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW), root.getActionMap(),
                actionId, KeyStroke.getKeyStroke(keyCode, TERMINAL_SAFE_MASK), action);
    }

    private static void bind(InputMap inputMap, ActionMap actionMap, String id, KeyStroke keyStroke, Action action) {
        inputMap.put(keyStroke, id);
        actionMap.put(id, action);
        MenuCommands.identify(action, id);
        action.putValue(Action.ACCELERATOR_KEY, keyStroke);
    }
}
