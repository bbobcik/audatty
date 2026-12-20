package cz.auderis.audatty.app.gui.connection;

import javax.swing.Icon;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;

/**
 * Provides node icon behavior for desktop application code.
 */
public record NodeIcon(Color color, NodeIconKind kind) implements Icon {

    /**
     * {@inheritDoc}
     */
    @Override
    public void paintIcon(Component component, Graphics graphics, int x, int y) {
        Color ink = color;
        Color cutout = Color.WHITE;
        if (component instanceof javax.swing.tree.DefaultTreeCellRenderer renderer
                && renderer.getForeground() != null && renderer.getForeground().equals(renderer.getTextSelectionColor())
                && !renderer.getTextSelectionColor().equals(renderer.getTextNonSelectionColor())) {
            ink = renderer.getTextSelectionColor();
            cutout = renderer.getBackgroundSelectionColor();
        }
        graphics.setColor(ink);
        switch (kind) {
            case APPLICATION -> {
                graphics.fillRoundRect(x + 2, y + 2, 12, 12, 3, 3);
                graphics.setColor(cutout);
                graphics.fillRect(x + 5, y + 5, 6, 1);
                graphics.fillRect(x + 5, y + 8, 6, 1);
                graphics.fillRect(x + 5, y + 11, 6, 1);
            }
            case GROUP -> {
                graphics.fillRoundRect(x + 1, y + 5, 14, 10, 3, 3);
                graphics.fillRoundRect(x + 3, y + 2, 7, 5, 2, 2);
            }
            case SERVER -> {
                graphics.fillRoundRect(x + 3, y + 1, 10, 14, 3, 3);
                graphics.setColor(cutout);
                graphics.fillRect(x + 5, y + 4, 6, 1);
                graphics.fillRect(x + 5, y + 8, 6, 1);
                graphics.fillRect(x + 5, y + 12, 6, 1);
            }
            case SESSION_ACTIVE -> {
                graphics.fillOval(x + 2, y + 2, 12, 12);
                graphics.setColor(cutout);
                graphics.fillOval(x + 6, y + 6, 4, 4);
            }
            case SESSION_HELD -> {
                graphics.fillOval(x + 2, y + 2, 12, 12);
                graphics.setColor(cutout);
                graphics.fillRect(x + 5, y + 5, 2, 6);
                graphics.fillRect(x + 9, y + 5, 2, 6);
            }
            case SESSION_DISCONNECTED -> {
                graphics.drawOval(x + 2, y + 2, 12, 12);
                graphics.drawLine(x + 5, y + 8, x + 11, y + 8);
            }
            case SESSION_CONNECTING -> {
                graphics.drawOval(x + 2, y + 2, 12, 12);
                graphics.drawLine(x + 8, y + 4, x + 8, y + 8);
                graphics.drawLine(x + 8, y + 8, x + 11, y + 9);
            }
            case SESSION_DISCONNECTING -> {
                graphics.drawRect(x + 3, y + 3, 10, 10);
                graphics.fillRect(x + 6, y + 6, 4, 4);
            }
            case SESSION_FAILED, SESSION_CLOSE_FAILED -> {
                if (kind == NodeIconKind.SESSION_CLOSE_FAILED) graphics.fillRect(x + 2, y + 2, 12, 12);
                else graphics.fillOval(x + 2, y + 2, 12, 12);
                graphics.setColor(cutout);
                graphics.drawLine(x + 5, y + 5, x + 11, y + 11);
                graphics.drawLine(x + 11, y + 5, x + 5, y + 11);
            }
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int getIconWidth() {
        return 16;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int getIconHeight() {
        return 16;
    }
}
