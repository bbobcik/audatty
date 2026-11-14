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
        super(new MigLayout("insets 3, fillx, wrap 2", "[0,grow,fill][0,grow,fill]", ""));
        for (var action : new javax.swing.Action[]{actions.addGroup(), actions.addServer(), actions.duplicateNode(),
                actions.moveUp(), actions.moveDown(), actions.deleteNode()}) {
            add(new JButton(action), "growx, wmin 0");
        }
    }
}
