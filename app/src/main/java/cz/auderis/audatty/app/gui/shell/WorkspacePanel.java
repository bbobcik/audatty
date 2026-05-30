package cz.auderis.audatty.app.gui.shell;

import com.google.inject.Inject;
import net.miginfocom.swing.MigLayout;

import javax.swing.JComponent;
import javax.swing.JPanel;

/**
 * Hosts the content for the currently selected connection manager node.
 */
public final class WorkspacePanel extends JPanel {

    private static final long serialVersionUID = 1L;

    @Inject
    public WorkspacePanel() {
        super(new MigLayout("insets 0, fill", "[grow,fill]", "[grow,fill]"));
    }

    /**
     * Replaces the current workspace content.
     */
    public void showContent(JComponent content) {
        removeAll();
        add(content, "grow");
        revalidate();
        repaint();
    }
}
