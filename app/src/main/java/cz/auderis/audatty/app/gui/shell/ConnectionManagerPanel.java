package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.GuiDefaults;
import cz.auderis.audatty.app.gui.presentation.PresentationPalettePanel;
import net.miginfocom.swing.MigLayout;

import javax.swing.JPanel;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import java.awt.BorderLayout;
import java.awt.Dimension;

/**
 * Left-side connection manager containing the tree and presentation palette.
 */
public final class ConnectionManagerPanel extends JPanel {

    private static final long serialVersionUID = 1L;
    public ConnectionManagerPanel(
            JTree connectionTree,
            PresentationPalettePanel presentationPalettePanel
    ) {
        super(new BorderLayout());
        setMinimumSize(new Dimension(0, 0));
        add(header(), BorderLayout.NORTH);
        var scroll = new JScrollPane(connectionTree);
        scroll.setBorder(null);
        var body = new JPanel(new BorderLayout());
        body.add(scroll, BorderLayout.CENTER);
        body.add(presentationPalettePanel, BorderLayout.EAST);
        add(body, BorderLayout.CENTER);
    }

    private static JPanel header() {
        var header = new JPanel(new MigLayout("insets 2 6, fillx", "[0,grow,fill]", ""));
        header.setBackground(GuiDefaults.TOOL_SURFACE);
        header.setBorder(javax.swing.BorderFactory.createMatteBorder(0, 0, 1, 0, GuiDefaults.TOOL_EDGE));
        var label = new JLabel("Connections");
        GuiDefaults.applySummaryFont(label);
        header.add(label, "wmin 0");
        return header;
    }
}
