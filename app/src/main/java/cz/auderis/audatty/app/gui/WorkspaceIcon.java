package cz.auderis.audatty.app.gui;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** Small action icons for the workspace and its menus. Color follows the action or state. */
public enum WorkspaceIcon implements Icon {
    CONNECT(GuiPalette.ACTION), NEW_CONNECTION(GuiPalette.ACTION), FIND(GuiPalette.ACTION), CONNECTIONS(GuiPalette.ACTION),
    OVERVIEW(GuiPalette.ACTION), FOCUS(GuiPalette.SECONDARY), SETTINGS(GuiPalette.SECONDARY), FILES(GuiPalette.SECONDARY),
    ADD_SERVER(GuiPalette.ACTION), ADD_GROUP(GuiPalette.ACTION), DUPLICATE(GuiPalette.ACTION), UP(GuiPalette.SECONDARY), DOWN(GuiPalette.SECONDARY), REMOVE(GuiPalette.DESTRUCTIVE),
    RECONNECT(GuiPalette.ACTION), DISCONNECT(GuiPalette.ATTENTION), EDIT(GuiPalette.ACTION), KEY(GuiPalette.SECONDARY), INSPECT(GuiPalette.ACTION), CLOSE(GuiPalette.SECONDARY),
    MOVE_WINDOW(GuiPalette.ACTION), PLAY(GuiPalette.ACTION),
    ALARM(GuiPalette.SECONDARY), ALARM_ARMED(GuiPalette.CONNECTED), ALARM_ACKNOWLEDGED(GuiPalette.SECONDARY),
    NOTIFICATION(GuiPalette.SECONDARY), NOTIFICATION_PENDING(GuiPalette.ATTENTION), NOTIFICATION_ACKNOWLEDGED(GuiPalette.SECONDARY),
    KEYBOARD_ACTIVE(GuiPalette.CONNECTED), KEYBOARD_IDLE(GuiPalette.SECONDARY), KEYBOARD_OFF(GuiPalette.SECONDARY),
    INPUT_KEYBOARD_DISABLED(GuiPalette.ATTENTION), INPUT_MOUSE_DISABLED(GuiPalette.ATTENTION), INPUT_ALL_DISABLED(GuiPalette.ATTENTION), SNIPPET_LOCK(GuiPalette.HELD),
    READY(GuiPalette.CONNECTED), WAITING(GuiPalette.ATTENTION), ERROR(GuiPalette.FAILURE), INACTIVE(GuiPalette.SECONDARY);

    private final GuiPalette role;

    WorkspaceIcon(GuiPalette role) {
        this.role = role;
    }

    @Override public int getIconWidth() { return 16; }
    @Override public int getIconHeight() { return 16; }

    @Override
    public void paintIcon(Component component, Graphics graphics, int x, int y) {
        var g = (Graphics2D) graphics.create(x, y, getIconWidth(), getIconHeight());
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(role.on(component));
            g.setStroke(new BasicStroke(1.45f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (this) {
                case PLAY -> g.fillPolygon(new int[]{5, 12, 5}, new int[]{3, 8, 13}, 3);
                case ALARM, ALARM_ARMED, ALARM_ACKNOWLEDGED -> {
                    g.drawOval(3, 3, 10, 10);
                    g.drawPolyline(new int[]{8, 8, 10}, new int[]{5, 8, 9}, 3);
                    g.drawLine(2, 4, 5, 1);
                    g.drawLine(11, 1, 14, 4);
                    g.drawLine(5, 12, 3, 15);
                    g.drawLine(11, 12, 13, 15);
                    if (this == ALARM_ARMED) g.fillOval(10, 10, 5, 5);
                    if (this == ALARM_ACKNOWLEDGED) g.drawLine(3, 13, 13, 3);
                }
                case NOTIFICATION, NOTIFICATION_PENDING, NOTIFICATION_ACKNOWLEDGED -> {
                    g.drawArc(4, 3, 8, 8, 0, 180);
                    g.drawPolyline(new int[]{4, 4, 2, 14, 12, 12}, new int[]{7, 10, 12, 12, 10, 7}, 6);
                    g.drawLine(7, 14, 9, 14);
                    if (this == NOTIFICATION_PENDING) {
                        g.fillRoundRect(5, 5, 6, 7, 3, 3);
                        g.drawLine(1, 5, 3, 2);
                        g.drawLine(13, 2, 15, 5);
                    }
                }
                case KEYBOARD_ACTIVE, KEYBOARD_IDLE, KEYBOARD_OFF, INPUT_KEYBOARD_DISABLED -> {
                    g.drawRoundRect(1, 4, 14, 8, 2, 2);
                    if (this == KEYBOARD_OFF) g.drawLine(3, 13, 13, 3);
                    else {
                        g.drawLine(5, 10, 11, 10);
                        for (int key = 4; key <= 12; key += 2) g.fillRect(key, 7, 1, 1);
                        if (this == KEYBOARD_ACTIVE) g.fillOval(11, 0, 4, 4);
                        if (this == INPUT_KEYBOARD_DISABLED) g.drawLine(3, 13, 13, 3);
                    }
                }
                case INPUT_MOUSE_DISABLED -> {
                    g.drawRoundRect(4, 1, 8, 14, 5, 5);
                    g.drawLine(8, 2, 8, 6);
                    g.drawLine(3, 13, 13, 3);
                }
                case INPUT_ALL_DISABLED, SNIPPET_LOCK -> {
                    g.drawRoundRect(3, 7, 10, 7, 2, 2);
                    g.drawArc(5, 1, 6, 10, 0, 180);
                    g.fillOval(7, 9, 2, 2);
                }
                case RECONNECT -> {
                    g.drawArc(3, 3, 10, 10, 30, 300);
                    g.drawPolyline(new int[]{13, 13, 9}, new int[]{2, 6, 6}, 3);
                }
                case DISCONNECT -> g.drawRect(4, 4, 8, 8);
                case EDIT -> {
                    g.drawLine(4, 12, 12, 4);
                    g.drawPolyline(new int[]{10, 13, 14}, new int[]{3, 6, 5}, 3);
                    g.drawLine(3, 13, 7, 13);
                }
                case KEY -> {
                    g.drawOval(2, 3, 6, 6);
                    g.drawLine(7, 8, 13, 14);
                    g.drawLine(11, 11, 13, 9);
                }
                case INSPECT -> {
                    g.drawOval(2, 2, 12, 12);
                    g.drawLine(8, 7, 8, 11);
                    g.fillOval(7, 4, 2, 2);
                }
                case CLOSE -> {
                    g.drawLine(4, 4, 12, 12);
                    g.drawLine(12, 4, 4, 12);
                }
                case MOVE_WINDOW -> {
                    g.drawPolyline(new int[]{7, 3, 3, 12, 12}, new int[]{4, 4, 13, 13, 9}, 5);
                    g.drawPolyline(new int[]{9, 14, 14}, new int[]{2, 2, 7}, 3);
                    g.drawLine(8, 8, 14, 2);
                }
                case CONNECT -> {
                    g.drawPolyline(new int[]{3, 6, 3}, new int[]{4, 7, 10}, 3);
                    g.drawLine(8, 11, 13, 11);
                }
                case NEW_CONNECTION -> {
                    g.drawRoundRect(2, 3, 11, 8, 2, 2);
                    g.drawLine(4, 13, 8, 13);
                    g.setColor(component == null ? Color.WHITE : component.getBackground());
                    g.fillRect(8, 7, 7, 7);
                    g.setColor(role.on(component));
                    g.drawLine(8, 11, 14, 11);
                    g.drawLine(11, 8, 11, 14);
                }
                case FIND -> {
                    g.drawOval(2, 2, 8, 8);
                    g.drawLine(9, 9, 13, 13);
                }
                case CONNECTIONS -> {
                    g.drawRoundRect(2, 3, 12, 10, 2, 2);
                    g.drawLine(6, 3, 6, 13);
                    g.drawLine(8, 7, 12, 7);
                    g.drawLine(8, 10, 11, 10);
                }
                case OVERVIEW -> {
                    g.drawRect(2, 3, 5, 4);
                    g.drawRect(10, 3, 4, 4);
                    g.drawRect(2, 10, 5, 4);
                    g.drawRect(10, 10, 4, 4);
                }
                case FOCUS -> {
                    g.drawPolyline(new int[]{2, 2, 5}, new int[]{5, 2, 2}, 3);
                    g.drawPolyline(new int[]{10, 13, 13}, new int[]{2, 2, 5}, 3);
                    g.drawPolyline(new int[]{2, 2, 5}, new int[]{10, 13, 13}, 3);
                    g.drawPolyline(new int[]{10, 13, 13}, new int[]{13, 13, 10}, 3);
                }
                case SETTINGS -> {
                    g.drawLine(2, 4, 14, 4);
                    g.drawLine(2, 8, 14, 8);
                    g.drawLine(2, 12, 14, 12);
                    g.fillRoundRect(5, 2, 3, 5, 2, 2);
                    g.fillRoundRect(9, 6, 3, 5, 2, 2);
                    g.fillRoundRect(5, 10, 3, 5, 2, 2);
                }
                case FILES -> {
                    g.drawPolyline(new int[]{2, 2, 6, 8, 14, 13, 2}, new int[]{13, 4, 4, 6, 6, 13, 13}, 7);
                }
                case ADD_SERVER -> {
                    g.drawRoundRect(2, 2, 11, 4, 2, 2);
                    g.drawRoundRect(2, 8, 6, 4, 2, 2);
                    g.drawLine(4, 4, 5, 4);
                    g.drawLine(9, 11, 15, 11);
                    g.drawLine(12, 8, 12, 14);
                }
                case ADD_GROUP -> {
                    g.drawPolyline(new int[]{12, 3, 2, 2, 6, 8, 13}, new int[]{13, 13, 12, 4, 4, 6, 6}, 7);
                    g.drawLine(9, 10, 15, 10);
                    g.drawLine(12, 7, 12, 13);
                }
                case DUPLICATE -> {
                    g.drawRect(2, 2, 8, 8);
                    g.drawRect(6, 6, 8, 8);
                }
                case UP -> g.drawPolyline(new int[]{4, 8, 12}, new int[]{10, 6, 10}, 3);
                case DOWN -> g.drawPolyline(new int[]{4, 8, 12}, new int[]{6, 10, 6}, 3);
                case REMOVE -> {
                    g.drawLine(3, 4, 13, 4);
                    g.drawLine(6, 2, 10, 2);
                    g.drawRect(5, 5, 6, 8);
                    g.drawLine(8, 7, 8, 11);
                }
                case READY -> g.drawPolyline(new int[]{4, 7, 12}, new int[]{8, 11, 5}, 3);
                case WAITING -> {
                    g.drawOval(3, 3, 10, 10);
                    g.drawPolyline(new int[]{8, 8, 10}, new int[]{5, 8, 10}, 3);
                }
                case ERROR -> {
                    g.drawOval(3, 3, 10, 10);
                    g.drawLine(8, 5, 8, 8);
                    g.fillOval(7, 10, 2, 2);
                }
                case INACTIVE -> g.drawLine(4, 8, 12, 8);
            }
        } finally {
            g.dispose();
        }
    }
}
