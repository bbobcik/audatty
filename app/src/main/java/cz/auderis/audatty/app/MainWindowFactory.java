package cz.auderis.audatty.app;

import com.google.inject.Inject;
import cz.auderis.audatty.settings.CursorStyle;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.TerminalThemeName;
import cz.auderis.audatty.terminal.swing.TerminalCursorStyle;
import cz.auderis.audatty.terminal.swing.TerminalPanelPreferences;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicy;
import cz.auderis.audatty.terminal.swing.TerminalTheme;
import lombok.RequiredArgsConstructor;
import net.miginfocom.swing.MigLayout;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.KeyStroke;
import javax.swing.WindowConstants;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.event.InputEvent;
import java.io.IOException;

@RequiredArgsConstructor(onConstructor_ = @Inject)
public final class MainWindowFactory {

    private final TerminalPanel terminalPanel;
    private final TerminalSessionCoordinator sessionCoordinator;
    private final ApplicationSettingsStore settingsStore;
    private Action connectAction;
    private Action disconnectAction;
    private Action reconnectAction;
    private Action specialKeyModeAction;
    private TerminalSessionStatus lastStatus = TerminalSessionStatus.disconnected(false);

    public JFrame create() {
        JFrame frame = new JFrame("Audatty");
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        installRuntimePreferences(frame);
        installPasteConfirmation(frame);
        frame.setJMenuBar(menuBar(frame));
        frame.setContentPane(contentPane(frame));
        frame.setMinimumSize(new Dimension(720, 480));
        frame.setLocationByPlatform(true);
        frame.pack();
        return frame;
    }

    private JPanel contentPane(JFrame frame) {
        JLabel statusLabel = new JLabel("DISCONNECTED");
        sessionCoordinator.setStatusConsumer(status -> {
            lastStatus = status;
            updateStatusLabel(statusLabel);
            refreshActionState();
        });
        terminalPanel.addSpecialKeyModeListener(sentToServer -> {
            if (specialKeyModeAction != null) {
                specialKeyModeAction.putValue(Action.SELECTED_KEY, sentToServer);
            }
            updateStatusLabel(statusLabel);
        });
        sessionCoordinator.setDiagnosticConsumer(diagnostic ->
                JOptionPane.showMessageDialog(frame, diagnostic.message(), diagnostic.title(), JOptionPane.ERROR_MESSAGE));
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(terminalPanel, BorderLayout.CENTER);
        panel.add(statusBar(statusLabel), BorderLayout.SOUTH);
        ensureActions(frame);
        refreshActionState();
        updateStatusLabel(statusLabel);
        return panel;
    }

    private JPanel statusBar(JLabel statusLabel) {
        JPanel statusBar = new JPanel(new MigLayout("fillx, insets 4 8 4 8", "[grow]", ""));
        statusBar.add(statusLabel, "growx");
        return statusBar;
    }

    private JMenuBar menuBar(JFrame frame) {
        ensureActions(frame);
        JMenuBar menuBar = new JMenuBar();
        JMenu connection = new JMenu("Connection");
        connection.add(new JMenuItem(connectAction));
        connection.add(new JMenuItem(disconnectAction));
        connection.add(new JMenuItem(reconnectAction));
        connection.addSeparator();
        connection.add(new JMenuItem(action("Exit", KeyStroke.getKeyStroke('Q', InputEvent.CTRL_DOWN_MASK), () -> frame.dispose())));

        JMenu terminal = new JMenu("Terminal");
        terminal.add(new JMenuItem(action("Copy", KeyStroke.getKeyStroke('C', InputEvent.CTRL_DOWN_MASK), terminalPanel::copyVisibleTextToClipboard)));
        terminal.add(new JMenuItem(action("Paste", KeyStroke.getKeyStroke('V', InputEvent.CTRL_DOWN_MASK), terminalPanel::pasteClipboardText)));
        terminal.add(new JMenuItem(action("Clear Selection", null, terminalPanel::clearSelection)));
        terminal.addSeparator();
        terminal.add(new JCheckBoxMenuItem(specialKeyModeAction));

        JMenu view = new JMenu("View");
        view.add(new JMenuItem(action("Preferences", KeyStroke.getKeyStroke(',', InputEvent.CTRL_DOWN_MASK), () -> showPreferencesDialog(frame))));

        JMenu help = new JMenu("Help");
        help.add(new JMenuItem(action("About Audatty", null, () ->
                JOptionPane.showMessageDialog(frame, "Audatty", "About", JOptionPane.INFORMATION_MESSAGE))));

        menuBar.add(connection);
        menuBar.add(terminal);
        menuBar.add(view);
        menuBar.add(help);
        return menuBar;
    }

    private void ensureActions(JFrame frame) {
        if (connectAction != null) {
            return;
        }
        connectAction = action("Connect", KeyStroke.getKeyStroke('N', InputEvent.CTRL_DOWN_MASK), () -> showConnectDialog(frame));
        disconnectAction = action("Disconnect", KeyStroke.getKeyStroke('D', InputEvent.CTRL_DOWN_MASK), sessionCoordinator::disconnect);
        reconnectAction = action("Reconnect", KeyStroke.getKeyStroke('R', InputEvent.CTRL_DOWN_MASK), sessionCoordinator::reconnect);
        specialKeyModeAction = action(
                "Send Special Keys To Server",
                KeyStroke.getKeyStroke('K', InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK),
                () -> {
                    terminalPanel.setSpecialKeysSentToServer(!terminalPanel.specialKeysSentToServer());
                    specialKeyModeAction.putValue(Action.SELECTED_KEY, terminalPanel.specialKeysSentToServer());
                });
        specialKeyModeAction.putValue(Action.SELECTED_KEY, terminalPanel.specialKeysSentToServer());
    }

    private Action action(String name, KeyStroke accelerator, Runnable runnable) {
        AbstractAction action = new AbstractAction(name) {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                runnable.run();
            }
        };
        if (accelerator != null) {
            action.putValue(Action.ACCELERATOR_KEY, accelerator);
        }
        return action;
    }

    private void refreshActionState() {
        if (connectAction == null) {
            return;
        }
        connectAction.setEnabled(sessionCoordinator.canConnect());
        disconnectAction.setEnabled(sessionCoordinator.canDisconnect());
        reconnectAction.setEnabled(sessionCoordinator.canReconnect());
    }

    private void updateStatusLabel(JLabel statusLabel) {
        String keyMode = terminalPanel.specialKeysSentToServer() ? "SPECIAL KEYS: SERVER" : "SPECIAL KEYS: APP";
        statusLabel.setText(lastStatus.displayText() + " | " + keyMode);
    }

    private void showConnectDialog(JFrame frame) {
        try {
            ApplicationSettings settings = settingsStore.load();
            new ConnectDialog().show(frame, settings).ifPresent(parameters -> {
                try {
                    settingsStore.save(new ApplicationSettings(
                            settings.applicationName(),
                            parameters.host(),
                            parameters.port(),
                            parameters.username(),
                            privateKeyFile(parameters),
                            settings.scrollbackSize(),
                            settings.terminalPreferences()));
                } catch (IOException ignored) {
                }
                sessionCoordinator.connect(parameters);
            });
        } catch (IOException exception) {
            javax.swing.JOptionPane.showMessageDialog(frame, exception.getMessage(), "Settings Error", javax.swing.JOptionPane.ERROR_MESSAGE);
        }
    }

    private void showPreferencesDialog(JFrame frame) {
        try {
            ApplicationSettings settings = settingsStore.load();
            new PreferencesDialog().show(frame, settings.terminalPreferences()).ifPresent(preferences -> {
                try {
                    ApplicationSettings updated = new ApplicationSettings(
                            settings.applicationName(),
                            settings.lastHost(),
                            settings.lastPort(),
                            settings.lastUsername(),
                            settings.lastPrivateKeyFile(),
                            preferences.scrollbackSize(),
                            preferences);
                    settingsStore.save(updated);
                    terminalPanel.applyPreferences(toTerminalPanelPreferences(preferences));
                } catch (IOException exception) {
                    JOptionPane.showMessageDialog(frame, exception.getMessage(), "Settings Error", JOptionPane.ERROR_MESSAGE);
                }
            });
        } catch (IOException exception) {
            JOptionPane.showMessageDialog(frame, exception.getMessage(), "Settings Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void installRuntimePreferences(JFrame frame) {
        try {
            terminalPanel.applyPreferences(toTerminalPanelPreferences(settingsStore.load().terminalPreferences()));
        } catch (IOException exception) {
            JOptionPane.showMessageDialog(frame, exception.getMessage(), "Settings Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void installPasteConfirmation(JFrame frame) {
        terminalPanel.setPasteConfirmation(text -> JOptionPane.showConfirmDialog(
                frame,
                "Paste " + lineCount(text) + " lines into the terminal?",
                "Confirm Multiline Paste",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION);
    }

    private TerminalPanelPreferences toTerminalPanelPreferences(TerminalPreferences preferences) {
        return new TerminalPanelPreferences(
                preferences.fontFamily(),
                preferences.fontSize(),
                preferences.theme() == TerminalThemeName.LIGHT ? TerminalTheme.light() : TerminalTheme.dark(),
                toTerminalCursorStyle(preferences.cursorStyle()),
                toTerminalPastePolicy(preferences.pastePolicy()));
    }

    private TerminalCursorStyle toTerminalCursorStyle(CursorStyle cursorStyle) {
        return switch (cursorStyle) {
            case BLOCK -> TerminalCursorStyle.BLOCK;
            case UNDERLINE -> TerminalCursorStyle.UNDERLINE;
            case BAR -> TerminalCursorStyle.BAR;
        };
    }

    private TerminalPastePolicy toTerminalPastePolicy(PastePolicy pastePolicy) {
        return switch (pastePolicy) {
            case CONFIRM_MULTILINE -> TerminalPastePolicy.CONFIRM_MULTILINE;
            case PASTE_IMMEDIATELY -> TerminalPastePolicy.PASTE_IMMEDIATELY;
            case REJECT_MULTILINE -> TerminalPastePolicy.REJECT_MULTILINE;
        };
    }

    private int lineCount(String text) {
        return text.isEmpty() ? 0 : (int) text.chars().filter(character -> character == '\n').count() + 1;
    }

    private String privateKeyFile(cz.auderis.audatty.ssh.SshConnectionParameters parameters) {
        return switch (parameters.authentication()) {
            case cz.auderis.audatty.ssh.SshAuthentication.Password ignored -> "";
            case cz.auderis.audatty.ssh.SshAuthentication.PublicKeyFile publicKey -> publicKey.privateKeyFile().toString();
        };
    }
}
