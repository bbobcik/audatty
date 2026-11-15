package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.app.gui.GuiDefaults;
import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;

/** Keeps the session identity and input status adjacent to its terminal. */
public final class SessionTerminalView extends JPanel {
    private static final long serialVersionUID = 1L;

    private final JLabel label = new JLabel();
    private final JLabel input = new JLabel("Disconnected") {
        @Override
        public Dimension getPreferredSize() {
            var size = super.getPreferredSize();
            return new Dimension(size.width + 6, size.height);
        }
    };
    private final JLabel environment = new JLabel();

    public SessionTerminalView(String name, JComponent terminal) {
        super(new BorderLayout());
        var header = new JPanel(new BorderLayout(6, 0));
        header.setBackground(GuiDefaults.TOOL_SURFACE);
        header.setBorder(BorderFactory.createEmptyBorder(1, 6, 1, 8));
        label.putClientProperty("html.disable", true);
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        label.setMinimumSize(new Dimension(0, 0));
        header.add(environment, BorderLayout.WEST);
        header.add(label, BorderLayout.CENTER);
        input.getAccessibleContext().setAccessibleName(input.getText());
        GuiDefaults.applyInfoFont(input);
        header.add(input, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);
        add(terminal, BorderLayout.CENTER);
        setSessionLabel(name);
    }

    public void setAppearance(SessionAppearance appearance) {
        appearance.applyToBadge(environment);
        setBorder(appearance.perimeter());
    }

    public void setSessionLabel(String name) {
        label.setText(name);
        label.setToolTipText(name);
        label.getAccessibleContext().setAccessibleName(name);
    }

    public void setInputState(boolean keyboardOwner, String state, boolean connected) {
        String text = connected ? keyboardOwner ? "Keyboard input" : "Keyboard input elsewhere" : state;
        if (!text.equals(input.getText())) {
            input.setText(text);
            input.getAccessibleContext().setAccessibleName(text);
        }
    }
}
