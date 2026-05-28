package cz.auderis.audatty.app;

import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.audatty.terminal.swing.TerminalPanelPreferences;

import javax.swing.JFrame;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

final class PresentationWindow extends JFrame {

    private static final long serialVersionUID = 1L;
    private static final int REFRESH_MILLIS = 250;

    private final transient TerminalPanel source;
    private final JTextArea mirror;
    private final transient Timer refreshTimer;

    PresentationWindow(String title, TerminalPanel source) {
        super("Presentation - " + title);
        this.source = source;
        this.mirror = new JTextArea();
        this.refreshTimer = new Timer(REFRESH_MILLIS, event -> refresh());

        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(contentPane());
        setMinimumSize(new Dimension(800, 520));
        setSize(new Dimension(960, 640));
        setLocationByPlatform(true);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                refreshTimer.stop();
            }
        });
        refreshTimer.start();
        refresh();
    }

    private JScrollPane contentPane() {
        TerminalPanelPreferences preferences = source.preferences();
        mirror.setEditable(false);
        mirror.setFocusable(false);
        mirror.setLineWrap(false);
        mirror.setFont(new Font(preferences.fontFamily(), Font.PLAIN, presentationFontSize(preferences.fontSize())));
        mirror.setForeground(preferences.theme().foreground());
        mirror.setBackground(preferences.theme().background());

        JScrollPane scrollPane = new JScrollPane(mirror);
        scrollPane.setBorder(null);
        return scrollPane;
    }

    private int presentationFontSize(int sourceFontSize) {
        return Math.max(sourceFontSize + 4, Math.round(sourceFontSize * 1.5f));
    }

    private void refresh() {
        String text = source.visibleText();
        if (!text.equals(mirror.getText())) {
            mirror.setText(text);
            mirror.setCaretPosition(0);
        }
    }

}
