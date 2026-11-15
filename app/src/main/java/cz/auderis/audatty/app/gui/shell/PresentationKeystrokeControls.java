package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.terminal.swing.PresentationKeystrokeMode;

import javax.swing.Action;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.Map;

/**
 * Icon-only keystroke overlay controls for the presenting session's toolbar.
 */
public final class PresentationKeystrokeControls extends JPanel {

    private static final long serialVersionUID = 1L;
    private transient Runnable focusAfterActivation = () -> {};

    public PresentationKeystrokeControls(Map<PresentationKeystrokeMode, Action> modes) {
        super(new FlowLayout(FlowLayout.LEADING, 0, 0));
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 0));
        getAccessibleContext().setAccessibleName("Presentation Keystrokes");
        var group = new ButtonGroup();
        for (var mode : PresentationKeystrokeMode.values()) {
            Action action = modes.get(mode);
            String name = (String) action.getValue(Action.NAME);
            var button = new JToggleButton(action);
            SessionTerminalView.configureToolbarButton(button, name, name);
            button.addActionListener(event -> focusAfterActivation.run());
            button.setIcon(new KeystrokeIcon(mode));
            group.add(button);
            add(button);
        }
    }

    void setFocusAfterActivation(Runnable request) {
        focusAfterActivation = request;
    }

    private record KeystrokeIcon(PresentationKeystrokeMode mode) implements Icon {

        private static final int SIZE = 18;

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D graphics2d = (Graphics2D) graphics.create();
            try {
                graphics2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                graphics2d.setColor(component.getForeground());
                graphics2d.drawRoundRect(x + 2, y + 3, 14, 11, 3, 3);
                graphics2d.setFont(component.getFont().deriveFont(Font.BOLD, 9f));
                switch (mode) {
                    case NONE -> graphics2d.drawLine(x + 3, y + 15, x + 16, y + 2);
                    case SPECIAL_ONLY -> graphics2d.drawString("*", x + 7, y + 12);
                    case SPECIAL_AND_FOLLOWING -> {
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
