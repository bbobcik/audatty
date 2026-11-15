package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.GuiDefaults;
import cz.auderis.audatty.app.gui.presentation.PresentationPalettePanel;
import net.miginfocom.swing.MigLayout;

import javax.swing.JPanel;
import javax.swing.Action;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTree;
import java.awt.BorderLayout;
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
            PresentationPalettePanel presentationPalettePanel,
            Action newConnection,
            Action findConnections
    ) {
        super(new BorderLayout());
        toolbar = toolbarPanel;
        setMinimumSize(new Dimension(0, 0));
        add(header(newConnection, findConnections), BorderLayout.NORTH);
        var scroll = new JScrollPane(connectionTree);
        scroll.setBorder(null);
        var body = new JPanel(new BorderLayout());
        body.add(scroll, BorderLayout.CENTER);
        body.add(presentationPalettePanel, BorderLayout.EAST);
        add(body, BorderLayout.CENTER);
        add(toolbarPanel, BorderLayout.SOUTH);
    }

    private static JPanel header(Action newConnection, Action findConnections) {
        var header = new JPanel(new MigLayout("insets 2 6, fillx, gap 2", "[0,grow,fill][][]", ""));
        header.setBackground(GuiDefaults.TOOL_SURFACE);
        header.setBorder(javax.swing.BorderFactory.createMatteBorder(0, 0, 1, 0, GuiDefaults.TOOL_EDGE));
        var label = new JLabel("Connections");
        GuiDefaults.applySummaryFont(label);
        header.add(label, "wmin 0");
        header.add(WorkspaceToolStrip.iconButton(new JButton(newConnection), "New Connection", "New Connection (Ctrl+Shift+N)"));
        header.add(WorkspaceToolStrip.iconButton(new JButton(findConnections), "Find Saved Connections", "Find Saved Connections (Ctrl+Shift+P)"));
        return header;
    }

    void setEditingToolbarVisible(boolean visible) {
        toolbar.setVisible(visible);
    }
}
