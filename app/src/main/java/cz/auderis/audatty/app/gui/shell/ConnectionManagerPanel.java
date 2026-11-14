package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.presentation.PresentationPalettePanel;
import net.miginfocom.swing.MigLayout;

import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import java.awt.Dimension;

/**
 * Left-side connection manager component containing the tree, toolbar, and presentation palette.
 */
public final class ConnectionManagerPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    private final ConnectionManagerToolbarPanel toolbar;

    public ConnectionManagerPanel(
            JTree connectionTree,
            ConnectionManagerToolbarPanel toolbarPanel,
            PresentationPalettePanel presentationPalettePanel
    ) {
        super(new MigLayout("insets 0, fill, gap 0, hidemode 3", "[0,grow,fill][]", "[0,grow,fill][]"));
        toolbar = toolbarPanel;
        setMinimumSize(new Dimension(0, 0));
        add(new JScrollPane(connectionTree), "cell 0 0, grow, wmin 0, hmin 0");
        add(presentationPalettePanel, "cell 1 0, growy");
        add(toolbarPanel, "cell 0 1 2 1, growx, wmin 0");
    }

    void setEditingToolbarVisible(boolean visible) {
        toolbar.setVisible(visible);
    }
}
