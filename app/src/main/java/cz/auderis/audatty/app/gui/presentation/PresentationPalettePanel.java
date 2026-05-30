package cz.auderis.audatty.app.gui.presentation;

import cz.auderis.audatty.terminal.swing.PresentationKeystrokeMode;
import net.miginfocom.swing.MigLayout;

import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JToggleButton;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.function.Consumer;

/**
 * Icon-only palette for presentation keystroke overlay controls.
 */
public final class PresentationPalettePanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final JToggleButton offButton;
    private final JToggleButton specialButton;
    private final JToggleButton followingButton;

    public PresentationPalettePanel(Consumer<PresentationKeystrokeMode> selectionConsumer) {
        super(new MigLayout("insets 4, gap 0, flowy", "[32!]", "[][][]"));
        setVisible(false);
        offButton = modeButton(PresentationKeystrokeMode.NONE, new PaletteIcon(PaletteIconKind.NONE), "Hide presentation keystrokes", selectionConsumer);
        specialButton = modeButton(PresentationKeystrokeMode.SPECIAL_ONLY, new PaletteIcon(PaletteIconKind.SPECIAL), "Show special keystrokes", selectionConsumer);
        followingButton = modeButton(PresentationKeystrokeMode.SPECIAL_AND_FOLLOWING, new PaletteIcon(PaletteIconKind.FOLLOWING), "Show special keystrokes and following printable keys", selectionConsumer);
        ButtonGroup group = new ButtonGroup();
        group.add(offButton);
        group.add(specialButton);
        group.add(followingButton);
        add(offButton, "w 28!, h 28!, wrap");
        add(specialButton, "w 28!, h 28!, wrap");
        add(followingButton, "w 28!, h 28!, wrap");
    }

    /**
     * Selects the visual state for the current presentation mode.
     */
    public void selectMode(PresentationKeystrokeMode mode) {
        offButton.setSelected(mode == PresentationKeystrokeMode.NONE);
        specialButton.setSelected(mode == PresentationKeystrokeMode.SPECIAL_ONLY);
        followingButton.setSelected(mode == PresentationKeystrokeMode.SPECIAL_AND_FOLLOWING);
    }

    private JToggleButton modeButton(
            PresentationKeystrokeMode mode,
            Icon icon,
            String tooltip,
            Consumer<PresentationKeystrokeMode> selectionConsumer
    ) {
        JToggleButton button = new JToggleButton(icon);
        button.setToolTipText(tooltip);
        button.setFocusable(false);
        button.addActionListener(event -> selectionConsumer.accept(mode));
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
