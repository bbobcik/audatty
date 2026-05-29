package cz.auderis.audatty.app;

import cz.auderis.audatty.terminal.swing.TerminalMirrorPanel;
import cz.auderis.audatty.terminal.swing.TerminalPanel;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

final class PresentationWindow extends JFrame {

    private static final long serialVersionUID = 1L;
    private static final int REFRESH_MILLIS = 250;
    private static PresentationWindow sharedWindow;

    private final JLabel presentationTitleLabel;
    private final JPanel contentPanel;
    private final transient Timer refreshTimer;
    private transient TerminalMirrorPanel mirror;
    private transient Runnable closeListener;

    private PresentationWindow() {
        super("Presentation");
        this.presentationTitleLabel = new JLabel("", SwingConstants.CENTER);
        this.contentPanel = new JPanel(new BorderLayout());
        this.refreshTimer = new Timer(REFRESH_MILLIS, event -> refresh());

        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(contentPanel);
        setMinimumSize(new Dimension(800, 520));
        setSize(new Dimension(960, 640));
        setLocationByPlatform(true);
        configureTitleLabel();
        installCloseShortcut();
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent event) {
                refreshTimer.stop();
                if (sharedWindow == PresentationWindow.this) {
                    sharedWindow = null;
                }
                if (closeListener != null) {
                    closeListener.run();
                }
            }
        });
    }

    static void present(String sessionTitle, String presentationTitle, TerminalPanel source, Runnable closeListener) {
        PresentationWindow window = sharedWindow;
        if (window == null || !window.isDisplayable()) {
            window = new PresentationWindow();
            sharedWindow = window;
        }
        window.closeListener = closeListener;
        window.showPresentation(sessionTitle, presentationTitle, source);
    }

    static void stopPresenting() {
        if (sharedWindow != null) {
            sharedWindow.dispose();
        }
    }

    static boolean isPresenting() {
        return sharedWindow != null && sharedWindow.isDisplayable();
    }

    private void showPresentation(String sessionTitle, String presentationTitle, TerminalPanel source) {
        setTitle("Presentation - " + sessionTitle);
        String title = presentationTitle == null ? "" : presentationTitle.trim();
        presentationTitleLabel.setText(title);
        presentationTitleLabel.setVisible(!title.isEmpty());
        presentationTitleLabel.setForeground(source.preferences().theme().foreground());
        presentationTitleLabel.setBackground(source.preferences().theme().background());
        if (mirror != null) {
            contentPanel.remove(mirror);
        }
        mirror = new TerminalMirrorPanel(source.screen(), source.preferences());
        contentPanel.add(presentationTitleLabel, BorderLayout.NORTH);
        contentPanel.add(mirror, BorderLayout.CENTER);
        contentPanel.revalidate();
        contentPanel.repaint();
        refreshTimer.start();
        refresh();
        setVisible(true);
        toFront();
    }

    private void configureTitleLabel() {
        presentationTitleLabel.setOpaque(true);
        presentationTitleLabel.setBorder(new EmptyBorder(18, 24, 14, 24));
        presentationTitleLabel.setFont(presentationTitleLabel.getFont().deriveFont(Font.BOLD, 28f));
    }

    private void installCloseShortcut() {
        contentPanel.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        contentPanel.getActionMap().put("close", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                dispose();
            }
        });
    }

    private void refresh() {
        if (mirror != null) {
            mirror.repaint();
        }
    }
}
