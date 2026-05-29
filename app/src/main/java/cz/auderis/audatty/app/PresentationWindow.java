package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.PresentationSettings;
import cz.auderis.audatty.terminal.swing.TerminalMirrorPanel;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import lombok.extern.slf4j.Slf4j;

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
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Optional;
import java.util.function.Consumer;

@Slf4j
final class PresentationWindow extends JFrame {

    private static final long serialVersionUID = 1L;
    private static final int REFRESH_MILLIS = 250;
    private static PresentationWindow sharedWindow;

    private final JLabel presentationTitleLabel;
    private final JLabel specialKeyOverlay;
    private final JPanel contentPanel;
    private final transient Timer refreshTimer;
    private final transient Timer specialKeyOverlayTimer;
    private transient TerminalMirrorPanel mirror;
    private transient Runnable closeListener;
    private transient TerminalPanel source;
    private transient Consumer<String> specialKeyListener;

    private PresentationWindow() {
        super("Presentation");
        this.presentationTitleLabel = new JLabel("", SwingConstants.CENTER);
        this.specialKeyOverlay = new JLabel("", SwingConstants.CENTER);
        this.contentPanel = new JPanel(new BorderLayout());
        this.refreshTimer = new Timer(REFRESH_MILLIS, event -> refresh());
        this.specialKeyOverlayTimer = new Timer(900, event -> specialKeyOverlay.setVisible(false));
        this.specialKeyOverlayTimer.setRepeats(false);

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
                log.info("Presentation window closed");
                refreshTimer.stop();
                specialKeyOverlayTimer.stop();
                detachSpecialKeyListener();
                if (sharedWindow == PresentationWindow.this) {
                    sharedWindow = null;
                }
                if (closeListener != null) {
                    closeListener.run();
                }
            }
        });
    }

    static void present(
            String sessionTitle,
            String presentationTitle,
            PresentationSettings presentationSettings,
            TerminalPanel source,
            Runnable closeListener
    ) {
        log.info("Presentation mode requested sessionTitle={} hasPresentationTitle={} showSpecialKeys={}",
                sessionTitle,
                presentationTitle != null && !presentationTitle.isBlank(),
                presentationSettings != null && presentationSettings.showSpecialKeys());
        PresentationWindow window = sharedWindow;
        if (window == null || !window.isDisplayable()) {
            window = new PresentationWindow();
            sharedWindow = window;
            log.debug("Created shared presentation window");
        }
        window.closeListener = closeListener;
        window.showPresentation(sessionTitle, presentationTitle, presentationSettings, source);
    }

    static void stopPresenting() {
        if (sharedWindow != null) {
            log.info("Presentation mode stop requested");
            sharedWindow.dispose();
        }
    }

    static boolean isPresenting() {
        return sharedWindow != null && sharedWindow.isDisplayable();
    }

    private void showPresentation(
            String sessionTitle,
            String presentationTitle,
            PresentationSettings presentationSettings,
            TerminalPanel source
    ) {
        setTitle("Presentation - " + sessionTitle);
        PresentationSettings effectiveSettings = presentationSettings == null
                ? PresentationSettings.defaults()
                : presentationSettings;
        String title = presentationTitle == null ? "" : presentationTitle.trim();
        presentationTitleLabel.setText(title);
        presentationTitleLabel.setVisible(!title.isEmpty());
        presentationTitleLabel.setForeground(parseColor(effectiveSettings.titleForegroundColor())
                .orElse(source.preferences().theme().foreground()));
        presentationTitleLabel.setBackground(parseColor(effectiveSettings.titleBackgroundColor())
                .orElse(source.preferences().theme().background()));
        presentationTitleLabel.setFont(new Font(
                effectiveSettings.titleFontFamily(),
                Font.BOLD,
                effectiveSettings.titleFontSize()));
        if (mirror != null) {
            contentPanel.remove(mirror);
        }
        detachSpecialKeyListener();
        this.source = source;
        mirror = new TerminalMirrorPanel(source.screen(), source.preferences());
        contentPanel.add(presentationTitleLabel, BorderLayout.NORTH);
        contentPanel.add(mirror, BorderLayout.CENTER);
        contentPanel.add(specialKeyOverlay, BorderLayout.SOUTH);
        attachSpecialKeyListener(effectiveSettings.showSpecialKeys());
        contentPanel.revalidate();
        contentPanel.repaint();
        refreshTimer.start();
        refresh();
        setVisible(true);
        toFront();
        log.info("Presentation window visible sessionTitle={}", sessionTitle);
    }

    private void configureTitleLabel() {
        presentationTitleLabel.setOpaque(true);
        presentationTitleLabel.setBorder(new EmptyBorder(18, 24, 14, 24));
        presentationTitleLabel.setFont(presentationTitleLabel.getFont().deriveFont(Font.BOLD, 28f));
        specialKeyOverlay.setOpaque(true);
        specialKeyOverlay.setVisible(false);
        specialKeyOverlay.setBorder(new EmptyBorder(8, 18, 8, 18));
        specialKeyOverlay.setFont(specialKeyOverlay.getFont().deriveFont(Font.BOLD, 22f));
    }

    private void attachSpecialKeyListener(boolean enabled) {
        specialKeyOverlay.setVisible(false);
        if (!enabled || source == null) {
            log.debug("Presentation special-key overlay disabled");
            return;
        }
        specialKeyOverlay.setForeground(source.preferences().theme().foreground());
        specialKeyOverlay.setBackground(source.preferences().theme().background());
        specialKeyListener = label -> {
            specialKeyOverlay.setText(label);
            specialKeyOverlay.setVisible(true);
            specialKeyOverlayTimer.restart();
        };
        source.addSpecialKeyPresentationListener(specialKeyListener);
        log.debug("Presentation special-key overlay enabled");
    }

    private void detachSpecialKeyListener() {
        if (source != null && specialKeyListener != null) {
            source.removeSpecialKeyPresentationListener(specialKeyListener);
            log.trace("Presentation special-key listener detached");
        }
        specialKeyListener = null;
        source = null;
    }

    private Optional<Color> parseColor(String text) {
        if (text == null || text.isBlank() || !text.matches("#[0-9a-fA-F]{6}")) {
            return Optional.empty();
        }
        return Optional.of(Color.decode(text));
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
