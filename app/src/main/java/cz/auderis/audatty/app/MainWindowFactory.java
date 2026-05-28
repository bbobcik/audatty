package cz.auderis.audatty.app;

import com.google.inject.Inject;
import cz.auderis.audatty.terminal.swing.PlaceholderTerminalPanel;
import lombok.RequiredArgsConstructor;
import net.miginfocom.swing.MigLayout;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.WindowConstants;
import java.awt.Dimension;

@RequiredArgsConstructor(onConstructor_ = @Inject)
public final class MainWindowFactory {

    private final PlaceholderTerminalPanel terminalPanel;

    public JFrame create() {
        JFrame frame = new JFrame("Audatty");
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        frame.setContentPane(contentPane());
        frame.setMinimumSize(new Dimension(720, 480));
        frame.setLocationByPlatform(true);
        frame.pack();
        return frame;
    }

    private JPanel contentPane() {
        JPanel panel = new JPanel(new MigLayout("fill, insets 16", "[grow]", "[][grow]"));
        panel.add(new JLabel("Audatty"), "wrap");
        panel.add(terminalPanel, "grow, push");
        return panel;
    }
}
