package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.GuiDefaults;
import cz.auderis.audatty.app.gui.WorkspaceIcon;
import javax.swing.AbstractButton;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JToggleButton;
import javax.swing.JPanel;
import javax.swing.JSeparator;
import net.miginfocom.swing.MigLayout;
import java.awt.Insets;

/** The main window's left strip for workspace and connection commands. */
final class WorkspaceToolStrip extends JPanel {
    private static final long serialVersionUID = 1L;

    WorkspaceToolStrip(Action connections, Action overview, Action compact, MainWindowActionSet actions, Action findConnections) {
        super(new MigLayout("insets 2, wrap 1, gap 0", "[center]", ""));
        setBackground(GuiDefaults.TOOL_SURFACE);
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, GuiDefaults.TOOL_EDGE));
        getAccessibleContext().setAccessibleName("Workspace controls");
        add(iconButton(new JToggleButton(connections), "Connection Manager", "Show or hide Connections"));
        add(iconButton(new JButton(overview), "Session Overview", "Session Overview (Ctrl+Shift+O)"));
        add(iconButton(new JButton(compact), "Compact Mode", "Compact Mode (Ctrl+Shift+M)"));
        addDivider();
        add(iconButton(new JButton(actions.connect()), "New Connection", "New Connection (Ctrl+Shift+N)"));
        add(iconButton(new JButton(findConnections), "Find Saved Connections", "Find Saved Connections (Ctrl+Shift+P)"));
        addDivider();
        add(treeButton(actions.addServer(), WorkspaceIcon.ADD_SERVER));
        add(treeButton(actions.addGroup(), WorkspaceIcon.ADD_GROUP));
        add(treeButton(actions.duplicateNode(), WorkspaceIcon.DUPLICATE));
        add(treeButton(actions.moveUp(), WorkspaceIcon.UP));
        add(treeButton(actions.moveDown(), WorkspaceIcon.DOWN));
        add(treeButton(actions.deleteNode(), WorkspaceIcon.REMOVE), "gaptop 3");
    }

    private void addDivider() {
        add(new JSeparator(), "growx, gapx 4, gapy 4");
    }

    private static JButton treeButton(Action action, WorkspaceIcon icon) {
        var button = new JButton(action);
        String name = (String) action.getValue(Action.NAME);
        iconButton(button, name, name);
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

    private static AbstractButton iconButton(AbstractButton button, String accessibleName, String tooltip) {
        button.setHideActionText(true);
        button.setFocusable(true);
        button.putClientProperty("JButton.buttonType", "toolBarButton");
        button.setMargin(new Insets(3, 4, 3, 4));
        button.getAccessibleContext().setAccessibleName(accessibleName);
        button.setToolTipText(tooltip);
        return button;
    }
}
