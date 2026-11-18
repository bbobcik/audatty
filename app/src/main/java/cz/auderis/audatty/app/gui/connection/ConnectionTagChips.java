package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.settings.TagDefinition;

import javax.swing.Icon;
import java.awt.Color;
import java.awt.Component;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.util.List;

public final class ConnectionTagChips {
    static final Color SWATCH_OUTLINE = new Color(85, 89, 96);

    private ConnectionTagChips() {}

    public static Icon icon(List<TagDefinition> tags, FontMetrics metrics) {
        if (tags.isEmpty()) {
            return null;
        }
        return new Icon() {
            @Override public int getIconWidth() {
                return tags.stream().mapToInt(tag -> metrics.stringWidth(tag.label()) + 14).sum();
            }

            @Override public int getIconHeight() {
                return metrics.getHeight() + 2;
            }

            @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
                var painter = graphics.create();
                try {
                    painter.setFont(metrics.getFont());
                    for (var tag : tags) {
                        int width = metrics.stringWidth(tag.label()) + 10;
                        int height = getIconHeight() - 1;
                        painter.setColor(background(tag.color()));
                        painter.fillRoundRect(x, y, width, height, 6, 6);
                        painter.setColor(new Color(50, 53, 59));
                        painter.drawRoundRect(x, y, width, height, 6, 6);
                        painter.drawString(tag.label(), x + 5, y + metrics.getAscent() + 1);
                        x += width + 4;
                    }
                } finally {
                    painter.dispose();
                }
            }
        };
    }

    public static Icon swatch(String name) {
        Color fill = background(name);
        return new Icon() {
            @Override public int getIconWidth() { return 12; }
            @Override public int getIconHeight() { return 12; }
            @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
                var painter = graphics.create();
                try {
                    painter.setColor(fill);
                    painter.fillRoundRect(x + 1, y + 1, 10, 10, 4, 4);
                    painter.setColor(SWATCH_OUTLINE);
                    painter.drawRoundRect(x + 1, y + 1, 10, 10, 4, 4);
                } finally {
                    painter.dispose();
                }
            }
        };
    }

    static Color background(String color) {
        return switch (color) {
            case "blue" -> new Color(190, 217, 252);
            case "teal" -> new Color(181, 230, 225);
            case "green" -> new Color(198, 234, 190);
            case "yellow" -> new Color(248, 231, 164);
            case "orange" -> new Color(255, 213, 169);
            case "red" -> new Color(249, 197, 199);
            case "purple" -> new Color(228, 207, 246);
            case null, default -> new Color(222, 226, 233);
        };
    }
}
