package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.WorkspaceIcon;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.Action;
import javax.swing.JPanel;

/**
 * Button palette for connection tree editing commands.
 */
public final class ConnectionManagerToolbarPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public ConnectionManagerToolbarPanel(MainWindowActionSet actions) {
        super(new MigLayout("insets 2 3, fillx, gap 2", "[][][][][][grow][]", ""));
        add(button(actions.addServer(), WorkspaceIcon.NEW_CONNECTION));
        add(button(actions.addGroup(), WorkspaceIcon.ADD_GROUP));
        add(button(actions.duplicateNode(), WorkspaceIcon.DUPLICATE));
        add(button(actions.moveUp(), WorkspaceIcon.UP));
        add(button(actions.moveDown(), WorkspaceIcon.DOWN));
        add(button(actions.deleteNode(), WorkspaceIcon.REMOVE), "skip");
    }

    private static JButton button(Action action, WorkspaceIcon icon) {
        var button = new JButton(action);
        String name = (String) action.getValue(Action.NAME);
        WorkspaceToolStrip.iconButton(button, name, name);
        button.setIcon(icon);
        action.addPropertyChangeListener(event -> {
            if (Action.NAME.equals(event.getPropertyName())) {
                var title = (String) event.getNewValue();
                button.getAccessibleContext().setAccessibleName(title);
                button.setToolTipText(title);
            }
        });
        return button;
    }
}
