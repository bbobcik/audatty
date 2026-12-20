package cz.auderis.audatty.app.gui;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.JTabbedPane;
import javax.swing.UIManager;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Rectangle;
import net.miginfocom.swing.MigLayout;
import static com.formdev.flatlaf.FlatClientProperties.*;

/** Category navigation shared by application, profile, and group settings. */
public final class SettingsTabs extends JTabbedPane {
    private static final long serialVersionUID = 1L;

    public SettingsTabs() {
        super(LEFT, SCROLL_TAB_LAYOUT);
        setFocusable(true);
        setMinimumSize(new Dimension(0, 0));
        putClientProperty(TABBED_PANE_TAB_HEIGHT, 29);
        putClientProperty(TABBED_PANE_TAB_INSETS, new java.awt.Insets(4, 11, 4, 11));
        putClientProperty(TABBED_PANE_MINIMUM_TAB_WIDTH, 112);
        putClientProperty(TABBED_PANE_TAB_ALIGNMENT, TABBED_PANE_ALIGN_LEADING);
        getAccessibleContext().setAccessibleName("Settings categories");
    }

    public void addPage(String title, JComponent content, boolean scroll) {
        var page = new JPanel(new BorderLayout());
        page.setBackground(UIManager.getColor("TextField.background"));
        var heading = new JLabel(title);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, heading.getFont().getSize2D() + 4));
        heading.setBorder(BorderFactory.createEmptyBorder(14, 18, 2, 18));
        page.add(heading, BorderLayout.NORTH);
        if (scroll) {
            var pane = scrollForm(content);
            pane.getViewport().setBackground(page.getBackground());
            page.add(pane, BorderLayout.CENTER);
        } else {
            var body = new JPanel(new MigLayout("insets 16 18, fill", "[0,grow,fill]", "[0,grow,fill]"));
            body.setOpaque(false);
            content.setOpaque(false);
            body.add(content);
            page.add(body, BorderLayout.CENTER);
        }
        addTab(title, page);
    }

    public static JScrollPane scrollForm(JComponent content) {
        var pane = new JScrollPane(content instanceof Scrollable ? content : new FormViewport(content));
        pane.setBorder(null);
        pane.setMinimumSize(new Dimension(0, 0));
        return pane;
    }

    @SuppressWarnings("serial")
    private static final class FormViewport extends JPanel implements Scrollable {
        FormViewport(JComponent content) {
            super(new MigLayout("insets 0, fillx, aligny top", "[0:pref:680,grow,fill]", ""));
            setOpaque(false);
            add(content, "growx, wmin 0");
        }

        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return orientation == SwingConstants.VERTICAL ? visible.height : visible.width;
        }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    public void reveal(JComponent field) {
        for (int index = 0; index < getTabCount(); index++) {
            if (javax.swing.SwingUtilities.isDescendingFrom(field, getComponentAt(index))) {
                setSelectedIndex(index);
                return;
            }
        }
    }
}
