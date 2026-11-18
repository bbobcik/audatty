package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.settings.TagDefinition;

import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.event.MouseEvent;
import java.util.List;
import java.util.stream.Collectors;

/** Lays out tag glyphs after the primary cell label in reading order. */
final class ConnectionTreeTagIcons {
    private static final int SIZE = 12;
    private static final int GAP = 4;
    private static final int STEP = SIZE + GAP;
    private static final int[] OUTLINE_X = {1, 7, 11, 7, 1};
    private static final int[] OUTLINE_Y = {2, 2, 6, 10, 10};

    private List<TagDefinition> tags = List.of();
    private String description = "";

    void update(List<TagDefinition> tags) {
        this.tags = tags;
        description = tags.isEmpty() ? "" : tags.stream().map(TagDefinition::label)
                .collect(Collectors.joining(", ", "Tags: ", ""));
    }

    String describe(String text) {
        if (tags.isEmpty()) return text;
        return text.isEmpty() ? description : text + " · " + description;
    }

    Dimension reserveSpace(Dimension size) {
        if (size != null) size.width += width();
        return size;
    }

    String tooltip(Component cell, MouseEvent event, String fallback) {
        if (event == null || tags.isEmpty()) return fallback;
        int x = event.getX();
        int offset = cell.getComponentOrientation().isLeftToRight() ? x - labelWidth(cell) : width() - 1 - x;
        if (offset < 0 || offset >= width() || offset % STEP < GAP) return fallback;
        return "Tag: " + tags.get(offset / STEP).label();
    }

    void paint(Component cell, Graphics graphics) {
        if (tags.isEmpty()) return;
        boolean leftToRight = cell.getComponentOrientation().isLeftToRight();
        int y = (cell.getHeight() - SIZE) / 2;
        int offset = labelWidth(cell) + GAP;
        for (var tag : tags) {
            if (offset + SIZE > cell.getWidth()) break;
            int x = leftToRight ? offset : cell.getWidth() - offset - SIZE;
            paintGlyph(graphics, x, y, tag.color());
            offset += STEP;
        }
    }

    private int width() {
        return tags.size() * STEP;
    }

    private int labelWidth(Component cell) {
        return cell.getPreferredSize().width - width();
    }

    private static void paintGlyph(Graphics graphics, int x, int y, String color) {
        var painter = graphics.create(x, y, SIZE, SIZE);
        try {
            painter.setColor(ConnectionTagChips.background(color));
            painter.fillPolygon(OUTLINE_X, OUTLINE_Y, OUTLINE_X.length);
            painter.setColor(ConnectionTagChips.SWATCH_OUTLINE);
            painter.drawPolygon(OUTLINE_X, OUTLINE_Y, OUTLINE_X.length);
            painter.setColor(Color.WHITE);
            painter.fillRect(3, 5, 2, 2);
        } finally {
            painter.dispose();
        }
    }
}
