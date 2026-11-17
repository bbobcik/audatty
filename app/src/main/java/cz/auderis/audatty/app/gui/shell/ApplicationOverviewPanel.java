package cz.auderis.audatty.app.gui.shell;

import net.miginfocom.swing.MigLayout;

import javax.swing.Action;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.util.List;

/**
 * Workspace view for the application root node.
 */
public final class ApplicationOverviewPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private final JPanel recent = new JPanel(new MigLayout("insets 0, hidemode 3", "[align center]"));

    public ApplicationOverviewPanel(Action connect, Action find, Action settings) {
        super(new MigLayout("insets 28, fill, align center, hidemode 3", "[align center]", "[grow][]8[]12[][][]16[] [grow]"));
        var heading = new JLabel("Open an SSH session");
        heading.setFont(heading.getFont().deriveFont(java.awt.Font.BOLD, heading.getFont().getSize2D() + 6));
        add(heading, "cell 0 1");
        add(new JLabel("Double-click a saved connection, or start a new one."), "cell 0 2");
        add(new JButton(connect), "cell 0 3");
        add(new JButton(find), "cell 0 4");
        add(new JButton(settings), "cell 0 5, gaptop 4");
        add(recent, "cell 0 6");
        recent.setVisible(false);
    }

    public void setRecentWorkspaces(List<Action> profiles) {
        recent.removeAll();
        recent.setVisible(!profiles.isEmpty());
        if (!profiles.isEmpty()) {
            recent.add(new JLabel("Recent workspace profiles"), "wrap");
            for (var profile : profiles) {
                var button = new JButton(profile);
                button.putClientProperty("html.disable", true);
                recent.add(button, "growx, wrap");
            }
        }
        revalidate();
        repaint();
    }
}
