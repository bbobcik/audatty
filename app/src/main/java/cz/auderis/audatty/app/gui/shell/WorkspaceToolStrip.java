package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.GuiDefaults;
import javax.swing.AbstractButton;
import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JToggleButton;
import javax.swing.JPanel;
import net.miginfocom.swing.MigLayout;
import java.awt.Insets;

/** Keeps the most useful pane commands one click from the terminal. */
final class WorkspaceToolStrip extends JPanel {
    private static final long serialVersionUID = 1L;

    WorkspaceToolStrip(Action connections, Action overview, Action compact) {
        super(new MigLayout("insets 2, wrap 1, gap 0", "[center]", ""));
        setBackground(GuiDefaults.TOOL_SURFACE);
        setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, GuiDefaults.TOOL_EDGE));
        getAccessibleContext().setAccessibleName("Workspace controls");
        add(iconButton(new JToggleButton(connections), "Connection Manager", "Show or hide Connections"));
        add(iconButton(new JButton(overview), "Session Overview", "Session Overview (Ctrl+Shift+O)"));
        add(iconButton(new JButton(compact), "Compact Mode", "Compact Mode (Ctrl+Shift+M)"));
    }

    static AbstractButton iconButton(AbstractButton button, String accessibleName, String tooltip) {
        button.setHideActionText(true);
        button.setFocusable(true);
        button.putClientProperty("JButton.buttonType", "toolBarButton");
        button.setMargin(new Insets(3, 4, 3, 4));
        button.getAccessibleContext().setAccessibleName(accessibleName);
        button.setToolTipText(tooltip);
        return button;
    }
}
