package cz.auderis.audatty.app.gui.shell;

import net.miginfocom.swing.MigLayout;

import javax.swing.Action;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;

/**
 * Workspace view for the application root node.
 */
public final class ApplicationOverviewPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public ApplicationOverviewPanel(Action connect, Action find, Action settings) {
        super(new MigLayout("insets 28, fill, align center", "[align center]", "[grow][]8[]12[][][] [grow]"));
        var heading = new JLabel("Open an SSH session");
        heading.setFont(heading.getFont().deriveFont(java.awt.Font.BOLD, heading.getFont().getSize2D() + 6));
        add(heading, "cell 0 1");
        add(new JLabel("Double-click a saved connection, or start a new one."), "cell 0 2");
        add(new JButton(connect), "cell 0 3");
        add(new JButton(find), "cell 0 4");
        add(new JButton(settings), "cell 0 5, gaptop 4");
    }
}
