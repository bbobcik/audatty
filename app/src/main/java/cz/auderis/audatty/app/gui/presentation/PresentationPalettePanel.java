package cz.auderis.audatty.app.gui.presentation;

import cz.auderis.audatty.terminal.swing.PresentationKeystrokeMode;
import net.miginfocom.swing.MigLayout;

import javax.swing.ButtonGroup;
import javax.swing.Action;
import javax.swing.Icon;
import javax.swing.JToggleButton;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Map;

/**
 * Icon-only palette for presentation keystroke overlay controls.
 */
public final class PresentationPalettePanel extends JPanel {

    private static final long serialVersionUID = 1L;

    public PresentationPalettePanel(Map<PresentationKeystrokeMode, Action> modes) {
        super(new MigLayout("insets 4, gap 0, flowy", "[32!]", "[][][]"));
        setVisible(false);
        var offButton = modeButton(modes.get(PresentationKeystrokeMode.NONE), new PaletteIcon(PaletteIconKind.NONE));
        var specialButton = modeButton(modes.get(PresentationKeystrokeMode.SPECIAL_ONLY), new PaletteIcon(PaletteIconKind.SPECIAL));
        var followingButton = modeButton(modes.get(PresentationKeystrokeMode.SPECIAL_AND_FOLLOWING), new PaletteIcon(PaletteIconKind.FOLLOWING));
        ButtonGroup group = new ButtonGroup();
        group.add(offButton);
        group.add(specialButton);
        group.add(followingButton);
        add(offButton, "w 28!, h 28!, wrap");
        add(specialButton, "w 28!, h 28!, wrap");
        add(followingButton, "w 28!, h 28!, wrap");
    }

    private static JToggleButton modeButton(Action action, Icon icon) {
        var button = new JToggleButton(action);
        button.setHideActionText(true);
        button.setIcon(icon);
        button.setToolTipText((String) action.getValue(Action.NAME));
        button.getAccessibleContext().setAccessibleName(button.getToolTipText());
        return button;
    }

    private enum PaletteIconKind {
        NONE, SPECIAL, FOLLOWING
    }

    private record PaletteIcon(PaletteIconKind kind) implements Icon {

        private static final int SIZE = 18;

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D graphics2d = (Graphics2D) graphics.create();
            try {
                graphics2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                graphics2d.setColor(component.isEnabled() ? new Color(40, 40, 40) : new Color(140, 140, 140));
                graphics2d.drawRoundRect(x + 2, y + 3, 14, 11, 3, 3);
                graphics2d.setFont(component.getFont().deriveFont(Font.BOLD, 9f));
                switch (kind) {
                    case NONE -> graphics2d.drawLine(x + 3, y + 15, x + 16, y + 2);
                    case SPECIAL -> graphics2d.drawString("*", x + 7, y + 12);
                    case FOLLOWING -> {
                        graphics2d.drawString("*", x + 4, y + 12);
                        graphics2d.drawString("+", x + 10, y + 12);
                    }
                }
            } finally {
                graphics2d.dispose();
            }
        }

        @Override
        public int getIconWidth() {
            return SIZE;
        }

        @Override
        public int getIconHeight() {
            return SIZE;
        }
    }
}
