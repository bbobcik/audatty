package cz.auderis.audatty.app.gui.presentation;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.AudattyArtwork;
import cz.auderis.audatty.app.gui.dialog.FontChoice;

import cz.auderis.audatty.app.gui.shell.SessionAppearance;
import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.win32.StdCallLibrary;
import cz.auderis.audatty.settings.PresentationSettings;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.swing.TerminalMirrorPanel;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.audatty.terminal.swing.TerminalPanelPreferences;
import lombok.extern.slf4j.Slf4j;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JLayeredPane;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Provides presentation window behavior for desktop application code.
 */

@Slf4j
public final class PresentationWindow extends JFrame {

    private static final long serialVersionUID = 1L;
    private static final int REFRESH_MILLIS = 250;
    private static final int FIT_DELAY_MILLIS = 400;
    private static final int LEFT_MOUSE_BUTTON = 0x01;
    private static PresentationWindow sharedWindow;

    private final JLabel presentationTitleLabel;
    private final JPanel badge = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEADING, 6, 3));
    private final JLabel environment = new JLabel();
    private final OverlayLabel specialKeyOverlay;
    private final JPanel contentPanel;
    private final MirrorLayeredPane mirrorLayer;
    private final transient Timer refreshTimer;
    private final transient Timer specialKeyOverlayTimer;
    private transient TerminalMirrorPanel mirror;
    private transient Runnable closeListener;
    private transient TerminalPanel source;
    private transient Consumer<String> specialKeyListener;
    private final transient Timer fitTimer;
    private Dimension chosenSize;
    private Dimension fittedSize;
    private transient TerminalSize fittedGrid;

    /**
     * Coordinates the presentation window helper behavior for the surrounding workflow.
     */
    private PresentationWindow(java.awt.GraphicsConfiguration display) {
        super("Presentation", display);
        setIconImages(AudattyArtwork.windowIcons());
        this.presentationTitleLabel = new JLabel("", SwingConstants.CENTER);
        this.specialKeyOverlay = new OverlayLabel();
        this.contentPanel = new JPanel(new BorderLayout());
        this.mirrorLayer = new MirrorLayeredPane();
        this.refreshTimer = new Timer(REFRESH_MILLIS, event -> refresh());
        this.specialKeyOverlayTimer = new Timer(900, event -> specialKeyOverlay.setVisible(false));
        this.specialKeyOverlayTimer.setRepeats(false);
        this.fitTimer = new Timer(FIT_DELAY_MILLIS, event -> fitAfterResize());
        this.fitTimer.setRepeats(false);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                if (!getSize().equals(fittedSize)) fitTimer.restart();
            }
        });

        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setContentPane(contentPanel);
        HelpSurfaces.mark(getRootPane(), "view.presentation");
        setMinimumSize(new Dimension(360, 200));
        setLocationByPlatform(true);
        configureTitleLabel();
        installCloseShortcut();
        addWindowListener(new WindowAdapter() {

            /**
             * {@inheritDoc}
             */
            @Override
            public void windowClosed(WindowEvent event) {
                log.info("Presentation window closed");
                refreshTimer.stop();
                specialKeyOverlayTimer.stop();
                fitTimer.stop();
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

    private void refresh() {
        if (mirror != null) {
            mirror.repaint();
            if (source != null && !source.screen().size().equals(fittedGrid)) fitToGrid();
        }
    }

    private void fitAfterResize() {
        if (leftMouseButtonDown()) {
            // Resizing under the pointer would fight a drag that has only paused.
            fitTimer.restart();
            return;
        }
        chosenSize = getSize();
        fitToGrid();
    }

    /** Shrinks the window around the grid, always starting from the size the presenter chose. */
    private void fitToGrid() {
        if (mirror == null || source == null || chosenSize == null || !isShowing()) return;
        fittedGrid = source.screen().size();
        if (getExtendedState() != NORMAL || fillsScreenSide()) return;
        int chromeWidth = getWidth() - mirrorLayer.getWidth();
        int chromeHeight = getHeight() - mirrorLayer.getHeight();
        var grid = mirror.fittedGridSize(new Dimension(chosenSize.width - chromeWidth, chosenSize.height - chromeHeight));
        var header = ((BorderLayout) contentPanel.getLayout()).getLayoutComponent(BorderLayout.NORTH);
        int width = Math.max(grid.width, header == null ? 0 : header.getPreferredSize().width) + chromeWidth;
        fittedSize = new Dimension(Math.max(getMinimumSize().width, Math.min(chosenSize.width, width)),
                Math.max(getMinimumSize().height, Math.min(chosenSize.height, grid.height + chromeHeight)));
        if (!fittedSize.equals(getSize())) {
            setSize(fittedSize);
            validate();
        }
    }

    /** Maximized and tiled windows span a side of the screen; their placement must be kept. */
    private boolean fillsScreenSide() {
        var config = getGraphicsConfiguration();
        var bounds = config.getBounds();
        var insets = getToolkit().getScreenInsets(config);
        return getWidth() >= bounds.width - insets.left - insets.right
                || getHeight() >= bounds.height - insets.top - insets.bottom;
    }

    private static boolean leftMouseButtonDown() {
        return Platform.isWindows()
                && (Native.load("user32", User32.class).GetAsyncKeyState(LEFT_MOUSE_BUTTON) & 0x8000) != 0;
    }

    public interface User32 extends StdCallLibrary {
        short GetAsyncKeyState(int key);
    }

    /**
     * Coordinates the configure title label helper behavior for the surrounding workflow.
     */
    private void configureTitleLabel() {
        presentationTitleLabel.setOpaque(true);
        presentationTitleLabel.setBorder(new EmptyBorder(6, 12, 6, 12));
        presentationTitleLabel.setFont(presentationTitleLabel.getFont()
                                                             .deriveFont(Font.BOLD, 28f));
        specialKeyOverlay.setVisible(false);
        specialKeyOverlay.setBorder(new EmptyBorder(10, 22, 10, 22));
        specialKeyOverlay.setFont(specialKeyOverlay.getFont()
                                                   .deriveFont(Font.BOLD, 22f));
        mirrorLayer.add(specialKeyOverlay, JLayeredPane.PALETTE_LAYER);
    }

    /**
     * Coordinates the install close shortcut helper behavior for the surrounding workflow.
     */
    private void installCloseShortcut() {
        contentPanel.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                    .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "close");
        contentPanel.getActionMap()
                    .put("close", new AbstractAction() {

                        /**
                         * {@inheritDoc}
                         */
                        @Override
                        public void actionPerformed(ActionEvent event) {
                            dispose();
                        }
                    });
    }

    /**
     * Coordinates the detach special key listener helper behavior for the surrounding workflow.
     */
    private void detachSpecialKeyListener() {
        if (source != null && specialKeyListener != null) {
            source.removeSpecialKeyPresentationListener(specialKeyListener);
            log.trace("Presentation special-key listener detached");
        }
        specialKeyListener = null;
        source = null;
    }

    public static void present(
            String sessionTitle,
            String presentationTitle,
            PresentationSettings presentationSettings,
            TerminalPanel source,
            SessionAppearance appearance,
            TerminalPanelPreferences preferences,
            Runnable closeListener
    ) {
        log.info("Presentation mode requested sessionTitle={} hasPresentationTitle={} showSpecialKeys={}",
                sessionTitle,
                presentationTitle != null && !presentationTitle.isBlank(),
                presentationSettings != null && presentationSettings.showSpecialKeys());
        PresentationWindow window = sharedWindow;
        if (window == null || !window.isDisplayable()) {
            window = new PresentationWindow(source.getGraphicsConfiguration());
            sharedWindow = window;
            log.debug("Created shared presentation window");
        }
        window.closeListener = closeListener;
        window.showPresentation(sessionTitle, presentationTitle, presentationSettings, source, appearance, preferences);
    }

    private void showPresentation(
            String sessionTitle,
            String presentationTitle,
            PresentationSettings presentationSettings,
            TerminalPanel source,
            SessionAppearance appearance,
            TerminalPanelPreferences preferences
    ) {
        setTitle("Presentation - " + sessionTitle);
        PresentationSettings effectiveSettings = presentationSettings == null
                ? PresentationSettings.defaults()
                : presentationSettings;
        String title = presentationTitle == null ? "" : presentationTitle.trim();
        presentationTitleLabel.setText(title);
        presentationTitleLabel.setVisible(!title.isEmpty());
        presentationTitleLabel.setForeground(parseColor(effectiveSettings.titleForegroundColor())
                .orElse(preferences.theme().foreground()));
        presentationTitleLabel.setBackground(parseColor(effectiveSettings.titleBackgroundColor())
                .orElse(preferences.theme().background()));
        presentationTitleLabel.setFont(FontChoice.title(effectiveSettings).font(Font.BOLD));
        if (mirror != null) {
            mirrorLayer.remove(mirror);
        }
        detachSpecialKeyListener();
        this.source = source;
        mirror = new TerminalMirrorPanel(source.screen(), preferences);
        var header = new JPanel(new BorderLayout());
        badge.add(environment);
        header.add(badge, BorderLayout.WEST);
        header.add(presentationTitleLabel, BorderLayout.CENTER);
        var previousHeader = ((BorderLayout) contentPanel.getLayout()).getLayoutComponent(BorderLayout.NORTH);
        if (previousHeader != null) contentPanel.remove(previousHeader);
        contentPanel.add(header, BorderLayout.NORTH);
        applyAppearance(appearance);
        mirrorLayer.setMirror(mirror);
        contentPanel.add(mirrorLayer, BorderLayout.CENTER);
        attachSpecialKeyListener();
        contentPanel.revalidate();
        contentPanel.repaint();
        refreshTimer.start();
        refresh();
        boolean opening = !isShowing();
        if (opening) sizeToGrid();
        setVisible(true);
        if (opening) chosenSize = getSize();
        fitToGrid();
        toFront();
        log.info("Presentation window visible sessionTitle={}", sessionTitle);
    }

    private void sizeToGrid() {
        pack();
        var config = getGraphicsConfiguration();
        var bounds = config.getBounds();
        var insets = getToolkit().getScreenInsets(config);
        int chromeWidth = getWidth() - mirrorLayer.getWidth();
        int chromeHeight = getHeight() - mirrorLayer.getHeight();
        var limit = new Dimension(bounds.width - insets.left - insets.right - chromeWidth,
                bounds.height - insets.top - insets.bottom - chromeHeight);
        var grid = mirror.preferredGridSize(limit);
        setSize(Math.min(limit.width, grid.width) + chromeWidth, Math.min(limit.height, grid.height) + chromeHeight);
    }

    public static void updateSourceAppearance(TerminalPanel source, SessionAppearance appearance) {
        if (sharedWindow != null && sharedWindow.source == source) sharedWindow.applyAppearance(appearance);
    }

    public static void updateSourceAppearance(TerminalPanel source, SessionAppearance appearance,
                                              TerminalPanelPreferences preferences) {
        if (sharedWindow != null && sharedWindow.source == source) {
            sharedWindow.applyAppearance(appearance);
            sharedWindow.mirror.applyPreferences(preferences);
            sharedWindow.fitToGrid();
        }
    }

    private void applyAppearance(SessionAppearance appearance) {
        appearance.applyToBadge(environment);
        badge.setVisible(environment.isVisible());
        contentPanel.setBorder(appearance.perimeter());
    }

    /**
     * Parses the parse color value from user or protocol input.
     */
    private Optional<Color> parseColor(String text) {
        if (text == null || text.isBlank() || !text.matches("#[0-9a-fA-F]{6}")) {
            return Optional.empty();
        }
        return Optional.of(Color.decode(text));
    }

    /**
     * Coordinates the attach special key listener helper behavior for the surrounding workflow.
     */
    private void attachSpecialKeyListener() {
        specialKeyOverlay.setVisible(false);
        if (source == null) {
            return;
        }
        specialKeyOverlay.setForeground(Color.WHITE);
        specialKeyListener = label -> {
            if (specialKeyOverlay.isVisible() && !specialKeyOverlay.getText()
                                                                   .isBlank()) {
                specialKeyOverlay.setText(specialKeyOverlay.getText() + ", " + label);
            } else {
                specialKeyOverlay.setText(label);
            }
            specialKeyOverlay.setVisible(true);
            mirrorLayer.revalidate();
            mirrorLayer.repaint();
            specialKeyOverlayTimer.restart();
        };
        source.addSpecialKeyPresentationListener(specialKeyListener);
        log.debug("Presentation special-key overlay listener enabled");
    }

    /**
     * Coordinates the stop presenting helper behavior for the surrounding workflow.
     */
    public static void stopPresenting() {
        if (sharedWindow != null) {
            log.info("Presentation mode stop requested");
            sharedWindow.dispose();
        }
    }

    public static boolean isPresenting() {
        return sharedWindow != null && sharedWindow.isDisplayable();
    }

    /**
     * Provides mirror layered pane behavior for desktop application code.
     */
    private static final class MirrorLayeredPane extends JLayeredPane {

        private static final long serialVersionUID = 1L;
        private transient TerminalMirrorPanel mirror;

        /**
         * Coordinates the set mirror helper behavior for the surrounding workflow.
         */
        void setMirror(TerminalMirrorPanel mirror) {
            if (this.mirror != null) {
                remove(this.mirror);
            }
            this.mirror = mirror;
            add(mirror, JLayeredPane.DEFAULT_LAYER);
            revalidate();
            repaint();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void doLayout() {

            /**
             * Provides overlay label behavior for desktop application code.
             */
            if (mirror != null) {
                mirror.setBounds(0, 0, getWidth(), getHeight());
            }
            for (Component component : getComponentsInLayer(JLayeredPane.PALETTE_LAYER)) {
                Dimension preferred = component.getPreferredSize();
                final int minimumWidth = Math.max(preferred.width, getWidth() / 2);
                final int maximumWidth = Math.max(1, getWidth() - 80);
                int width = Math.min(minimumWidth, maximumWidth);
                final int minimumHeight = Math.max(preferred.height, 48);
                final int maximumHeight = Math.max(48, getHeight() / 3);
                int height = Math.min(minimumHeight, maximumHeight);
                int x = Math.max(0, (getWidth() - width) / 2);
                int bandTop = getHeight() * 2 / 3;
                int y = bandTop + Math.max(0, (getHeight() - bandTop - height) / 2);
                component.setBounds(x, y, width, height);
            }
        }
    }

    /**
     * Provides overlay label behavior for the surrounding package.
     */
    private static final class OverlayLabel extends JLabel {

        private static final long serialVersionUID = 1L;

        private OverlayLabel() {
            super("", SwingConstants.CENTER);
            setOpaque(false);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D graphics2d = (Graphics2D) graphics.create();
            try {
                graphics2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                graphics2d.setColor(new Color(0, 0, 0, 170));
                graphics2d.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
            } finally {
                graphics2d.dispose();
            }
            super.paintComponent(graphics);
        }
    }
}
