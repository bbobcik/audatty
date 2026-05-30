package cz.auderis.audatty.app.gui.shell;

import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JPanel;

/**
 * Button palette for connection tree editing commands.
 */
public final class ConnectionManagerToolbarPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public ConnectionManagerToolbarPanel(MainWindowActionSet actions) {
        super(new MigLayout("insets 4, fillx", "[][][grow][][][]", ""));
        add(new JButton(actions.addGroup()), "");
        add(new JButton(actions.addServer()), "");
        add(new JButton(actions.duplicateNode()), "growx");
        add(new JButton(actions.moveUp()), "");
        add(new JButton(actions.moveDown()), "");
        add(new JButton(actions.deleteNode()), "");
    }
}
