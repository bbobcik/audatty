package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.presentation.PresentationPalettePanel;
import net.miginfocom.swing.MigLayout;

import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTree;

/**
 * Left-side connection manager component containing the tree, toolbar, and presentation palette.
 */
public final class ConnectionManagerPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public ConnectionManagerPanel(
            JTree connectionTree,
            ConnectionManagerToolbarPanel toolbarPanel,
            PresentationPalettePanel presentationPalettePanel
    ) {
        super(new MigLayout("insets 0, fill, gap 0", "[grow,fill][]", "[grow,fill][]"));
        add(new JScrollPane(connectionTree), "cell 0 0, grow");
        add(presentationPalettePanel, "cell 1 0, growy");
        add(toolbarPanel, "cell 0 1 2 1, growx");
    }
}
