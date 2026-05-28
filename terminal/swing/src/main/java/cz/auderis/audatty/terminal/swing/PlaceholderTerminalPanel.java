package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalBuffer;
import cz.auderis.audatty.terminal.core.TerminalSize;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;

public final class PlaceholderTerminalPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient TerminalBuffer buffer = new TerminalBuffer(new TerminalSize(80, 24));

    public PlaceholderTerminalPanel() {
        super(new BorderLayout());
        setBorder(BorderFactory.createLineBorder(Color.GRAY));
        setBackground(Color.BLACK);

        JLabel label = new JLabel("Terminal view placeholder: " + buffer.size().columns() + "x" + buffer.size().rows());
        label.setForeground(Color.LIGHT_GRAY);
        label.setFont(Font.decode(Font.MONOSPACED));
        label.setHorizontalAlignment(JLabel.CENTER);
        add(label, BorderLayout.CENTER);
    }
}
