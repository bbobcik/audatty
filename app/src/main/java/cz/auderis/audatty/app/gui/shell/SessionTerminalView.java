package cz.auderis.audatty.app.gui.shell;

import net.miginfocom.swing.MigLayout;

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
    private final JLabel input = new JLabel("Disconnected");
    private final JLabel environment = new JLabel();

    public SessionTerminalView(String name, JComponent terminal) {
        super(new BorderLayout());
        var header = new JPanel(new MigLayout("insets 3 7 3 7, fillx", "[][0,grow,fill][]", ""));
        label.putClientProperty("html.disable", true);
        label.setFont(label.getFont().deriveFont(Font.BOLD));
        label.setMinimumSize(new Dimension(0, 0));
        header.add(environment);
        header.add(label, "growx");
        input.getAccessibleContext().setAccessibleName(input.getText());
        header.add(input, "right");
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
