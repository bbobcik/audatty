package cz.auderis.audatty.app;

import com.google.inject.Inject;
import cz.auderis.audatty.app.config.ConfigurationEditorContext;
import cz.auderis.audatty.app.config.ConfigurationPanelAssembler;
import cz.auderis.audatty.app.config.ConfigurationTabModel;
import cz.auderis.audatty.app.config.ConfigurationTarget;
import cz.auderis.audatty.app.logging.AudattyLogging;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyService;
import cz.auderis.audatty.app.semantic.SessionFeaturePolicyState;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.mcp.api.McpAccessControl;
import cz.auderis.audatty.mcp.api.McpRuntime;
import cz.auderis.audatty.mcp.api.McpRuntimeStatus;
import cz.auderis.audatty.mcp.api.McpSessionOperationResult;
import cz.auderis.audatty.settings.AntiIdleSettings;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.ConfigurationEditCapability;
import cz.auderis.audatty.settings.ConfigurationScope;
import cz.auderis.audatty.settings.ConfigurationSourceType;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.CursorStyle;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.FontRenderingMode;
import cz.auderis.audatty.settings.InheritableAuthenticationSettings;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.InputSequence;
import cz.auderis.audatty.settings.McpAccessPreset;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.settings.PortForwardingKind;
import cz.auderis.audatty.settings.PortForwardingRule;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.settings.SensitiveTextEntry;
import cz.auderis.audatty.settings.SshConfigHost;
import cz.auderis.audatty.settings.SshConfigVirtualSource;
import cz.auderis.audatty.settings.SshKeepaliveSettings;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.TerminalThemeName;
import cz.auderis.audatty.settings.VirtualServerOverlay;
import cz.auderis.audatty.ssh.SshAuthentication;
import cz.auderis.audatty.ssh.SshAntiIdlePolicy;
import cz.auderis.audatty.ssh.SshConnectionParameters;
import cz.auderis.audatty.ssh.SshKeepalivePolicy;
import cz.auderis.audatty.ssh.SshPortForwardingKind;
import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSessionConnector;
import cz.auderis.audatty.ssh.SshTerminalIdentity;
import cz.auderis.audatty.ssh.SftpTransferService;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.TerminalParserPluginRegistry;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionFinding;
import cz.auderis.audatty.terminal.swing.TerminalCursorStyle;
import cz.auderis.audatty.terminal.swing.TerminalFontRendering;
import cz.auderis.audatty.terminal.swing.TerminalHyperlinkActivation;
import cz.auderis.audatty.terminal.swing.PresentationKeystrokeMode;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.audatty.terminal.swing.TerminalPanelPreferences;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicy;
import cz.auderis.audatty.terminal.swing.TerminalPasteReviewRequest;
import cz.auderis.audatty.terminal.swing.TerminalTheme;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JColorChooser;
import javax.swing.JCheckBoxMenuItem;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.JSplitPane;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.JToggleButton;
import javax.swing.KeyStroke;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;
import javax.swing.Icon;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.TreePath;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.KeyboardFocusManager;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.InputEvent;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Provides main window factory behavior for desktop application code.
 */

@Slf4j
@RequiredArgsConstructor(onConstructor_ = @Inject)
public final class MainWindowFactory {

    private static final TerminalSize DEFAULT_TERMINAL_SIZE = new TerminalSize(80, 24);
    private static final int DEFAULT_SCROLLBACK = 1_000;

    private final SshShellSessionConnector connector;
    private final SftpTransferService sftpTransferService;
    private final ApplicationSettingsStore settingsStore;
    private final AppMcpSessionRegistry mcpSessionRegistry;
    private final AppMcpSessionLifecycleService mcpSessionLifecycleService;
    private final McpRuntime mcpRuntime;
    private final McpAccessControl mcpAccessControl;
    private final TerminalFeaturePolicyService terminalFeaturePolicyService;
    private final ConfigurationPanelAssembler configurationPanelAssembler;

    private Action connectAction;
    private Action disconnectAction;
    private Action reconnectAction;
    private Action closeSessionAction;
    private Action copyAction;
    private Action pasteAction;
    private Action commandEditorAction;
    private Action inputSequencesAction;
    private Action sensitiveInputAction;
    private Action sessionDiagnosticsAction;
    private Action specialKeyModeAction;
    private Action presentationModeAction;
    private Action addGroupAction;
    private Action addServerAction;
    private Action duplicateNodeAction;
    private Action moveUpAction;
    private Action moveDownAction;
    private Action deleteNodeAction;
    private JLabel statusLabel;
    private JLabel mcpStatusLabel;
    private JPanel mainPanel;
    private JPanel presentationPalette;
    private JToggleButton presentationKeysOffButton;
    private JToggleButton presentationKeysSpecialButton;
    private JToggleButton presentationKeysFollowingButton;
    private JTree connectionTree;
    private DefaultTreeModel treeModel;
    private DefaultMutableTreeNode rootTreeNode;
    private DefaultMutableTreeNode internalRootTreeNode;
    private ApplicationSettings settings;
    private CommandEditorDialog commandEditorDialog;
    private InputSequenceDialog inputSequenceDialog;
    private ActiveSessionNode presentingSession;

    /**
     * Creates the create result.
     */
    public JFrame create() {
        log.trace("Creating main application window");
        JFrame frame = new JFrame("Audatty");
        frame.setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        settings = loadSettings(frame);
        mcpSessionLifecycleService.install(new SwingSessionLifecycleDelegate(frame));
        frame.setJMenuBar(menuBar(frame));
        frame.setContentPane(contentPane(frame));
        frame.setMinimumSize(new Dimension(920, 560));
        frame.setLocationByPlatform(true);
        frame.pack();
        log.info("Main application window created");
        return frame;
    }

    /**
     * Coordinates the content pane helper behavior for the surrounding workflow.
     */
    private JComponent contentPane(JFrame frame) {
        statusLabel = new JLabel("DISCONNECTED");
        mainPanel = new JPanel(new BorderLayout());
        rootTreeNode = new DefaultMutableTreeNode(new ApplicationNode(settings.applicationName()));
        internalRootTreeNode = toTree(settings.rootGroup());
        rootTreeNode.add(internalRootTreeNode);
        addSshConfigVirtualGroup(rootTreeNode);
        treeModel = new DefaultTreeModel(rootTreeNode);
        connectionTree = new JTree(treeModel);
        connectionTree.setRootVisible(true);
        connectionTree.setShowsRootHandles(true);
        connectionTree.setCellRenderer(new ConnectionTreeCellRenderer());
        connectionTree.addTreeSelectionListener(event -> showSelectedNode(frame));
        expandAllRows();

        JPanel managerPanel = new JPanel(new BorderLayout());
        managerPanel.add(new JScrollPane(connectionTree), BorderLayout.CENTER);
        managerPanel.add(managerButtons(), BorderLayout.SOUTH);
        presentationPalette = presentationPalette();
        managerPanel.add(presentationPalette, BorderLayout.EAST);

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, managerPanel, mainPanel);
        splitPane.setResizeWeight(0.0);
        splitPane.setDividerLocation(280);

        JPanel panel = new JPanel(new BorderLayout());
        panel.add(splitPane, BorderLayout.CENTER);
        panel.add(statusBar(), BorderLayout.SOUTH);
        connectionTree.setSelectionPath(new TreePath(rootTreeNode.getPath()));
        refreshActionState();
        return panel;
    }

    /**
     * Coordinates the manager buttons helper behavior for the surrounding workflow.
     */
    private JPanel managerButtons() {
        JPanel panel = new JPanel(new MigLayout("insets 4, fillx", "[][][grow][][][]", ""));
        panel.add(new JButton(addGroupAction), "");
        panel.add(new JButton(addServerAction), "");
        panel.add(new JButton(duplicateNodeAction), "growx");
        panel.add(new JButton(moveUpAction), "");
        panel.add(new JButton(moveDownAction), "");
        panel.add(new JButton(deleteNodeAction), "");
        return panel;
    }

    /**
     * Coordinates the presentation palette helper behavior for the surrounding workflow.
     */
    private JPanel presentationPalette() {
        JPanel panel = new JPanel(new MigLayout("insets 4, gap 0, flowy", "[32!]", "[][][]"));
        panel.setVisible(false);
        presentationKeysOffButton = presentationModeButton(PresentationKeystrokeMode.NONE, new PaletteIcon(PaletteIconKind.NONE), "Hide presentation keystrokes");
        presentationKeysSpecialButton = presentationModeButton(PresentationKeystrokeMode.SPECIAL_ONLY, new PaletteIcon(PaletteIconKind.SPECIAL), "Show special keystrokes");
        presentationKeysFollowingButton = presentationModeButton(PresentationKeystrokeMode.SPECIAL_AND_FOLLOWING, new PaletteIcon(PaletteIconKind.FOLLOWING), "Show special keystrokes and following printable keys");
        ButtonGroup group = new ButtonGroup();
        group.add(presentationKeysOffButton);
        group.add(presentationKeysSpecialButton);
        group.add(presentationKeysFollowingButton);
        panel.add(presentationKeysOffButton, "w 28!, h 28!, wrap");
        panel.add(presentationKeysSpecialButton, "w 28!, h 28!, wrap");
        panel.add(presentationKeysFollowingButton, "w 28!, h 28!, wrap");
        return panel;
    }

    /**
     * Coordinates the presentation mode button helper behavior for the surrounding workflow.
     */
    private JToggleButton presentationModeButton(PresentationKeystrokeMode mode, Icon icon, String tooltip) {
        JToggleButton button = new JToggleButton(icon);
        button.setToolTipText(tooltip);
        button.setFocusable(false);
        button.addActionListener(event -> setPresentationKeystrokeMode(mode));
        return button;
    }

    /**
     * Coordinates the status bar helper behavior for the surrounding workflow.
     */
    private JPanel statusBar() {
        mcpStatusLabel = new JLabel(mcpStatusText());
        JPanel statusBar = new JPanel(new MigLayout("fillx, insets 4 8 4 8", "[grow][]", ""));
        statusBar.add(statusLabel, "growx");
        statusBar.add(mcpStatusLabel);
        return statusBar;
    }

    private String mcpStatusText() {
        return "MCP: " + mcpRuntime.status()
                                   .state();
    }

    /**
     * Coordinates the menu bar helper behavior for the surrounding workflow.
     */
    private JMenuBar menuBar(JFrame frame) {
        ensureActions(frame);
        JMenuBar menuBar = new JMenuBar();

        JMenu connection = new JMenu("Connection");
        connection.add(new JMenuItem(connectAction));
        connection.add(new JMenuItem(disconnectAction));
        connection.add(new JMenuItem(reconnectAction));
        connection.add(new JMenuItem(closeSessionAction));
        connection.addSeparator();
        connection.add(new JMenuItem(addGroupAction));
        connection.add(new JMenuItem(addServerAction));
        connection.add(new JMenuItem(duplicateNodeAction));
        connection.add(new JMenuItem(moveUpAction));
        connection.add(new JMenuItem(moveDownAction));
        connection.addSeparator();
        connection.add(new JMenuItem(action("Exit", KeyStroke.getKeyStroke('Q', InputEvent.CTRL_DOWN_MASK), () -> frame.dispose())));

        JMenu terminal = new JMenu("Terminal");
        terminal.add(new JMenuItem(copyAction));
        terminal.add(new JMenuItem(pasteAction));
        terminal.add(new JMenuItem(commandEditorAction));
        terminal.add(new JMenuItem(inputSequencesAction));
        terminal.add(new JMenuItem(sensitiveInputAction));
        terminal.add(new JMenuItem(sessionDiagnosticsAction));
        terminal.addSeparator();
        terminal.add(new JCheckBoxMenuItem(specialKeyModeAction));

        JMenu view = new JMenu("View");
        view.add(new JMenuItem(action("Application Preferences", KeyStroke.getKeyStroke(',', InputEvent.CTRL_DOWN_MASK), () -> showPreferencesDialog(frame))));
        view.add(new JMenuItem(action("Focus Connection Tree", KeyStroke.getKeyStroke('L', InputEvent.CTRL_DOWN_MASK), () -> connectionTree.requestFocusInWindow())));
        view.add(new JCheckBoxMenuItem(presentationModeAction));

        JMenu help = new JMenu("Help");
        help.add(new JMenuItem(action("Diagnostics", null, () -> showDiagnostics(frame))));
        help.add(new JMenuItem(action("MCP Status", null, () -> showMcpStatus(frame))));
        help.add(new JMenuItem(action("Reset AI access", null, () -> resetMcpAccess(frame))));
        help.add(new JMenuItem(action("About Audatty", null, () -> JOptionPane.showMessageDialog(frame, "Audatty", "About", JOptionPane.INFORMATION_MESSAGE))));

        menuBar.add(connection);
        menuBar.add(terminal);
        menuBar.add(view);
        menuBar.add(help);
        return menuBar;
    }

    /**
     * Ensures the ensure actions state exists before it is used.
     */
    private void ensureActions(JFrame frame) {
        if (connectAction != null) {
            return;
        }
        connectAction = action("New Connection", KeyStroke.getKeyStroke('N', InputEvent.CTRL_DOWN_MASK), () -> showConnectFlow(frame));
        disconnectAction = action("Disconnect Selected Session", KeyStroke.getKeyStroke('D', InputEvent.CTRL_DOWN_MASK), this::disconnectSelectedSession);
        reconnectAction = action("Reconnect Selected Session", KeyStroke.getKeyStroke('R', InputEvent.CTRL_DOWN_MASK), this::reconnectSelectedSession);
        closeSessionAction = action("Close Selected Session", KeyStroke.getKeyStroke('W', InputEvent.CTRL_DOWN_MASK), () -> closeSelectedSession(frame));
        copyAction = action("Copy", KeyStroke.getKeyStroke('C', InputEvent.CTRL_DOWN_MASK), () -> selectedSession().ifPresent(session -> session.terminalPanel.copyVisibleTextToClipboard()));
        pasteAction = action("Paste", KeyStroke.getKeyStroke('V', InputEvent.CTRL_DOWN_MASK), () -> selectedSession().ifPresent(session -> session.terminalPanel.pasteClipboardText()));
        commandEditorAction = action("Command Editor", null, () -> showCommandEditor(frame));
        inputSequencesAction = action("Input Sequences", null, () -> showInputSequences(frame));
        sensitiveInputAction = action("Send Sensitive Text", null, () -> sendSensitiveText(frame));
        sessionDiagnosticsAction = action("Session Diagnostics", null, () -> showSessionDiagnostics(frame));
        presentationModeAction = action("Presentation Mode", null, this::togglePresentationMode);
        addGroupAction = action("Add Group", null, () -> addGroup(frame));
        addServerAction = action("Add Server", null, () -> addServer(frame));
        duplicateNodeAction = action("Duplicate", null, () -> duplicateSelectedNode(frame));
        moveUpAction = action("Move Up", null, () -> moveSelectedNode(frame, -1));
        moveDownAction = action("Move Down", null, () -> moveSelectedNode(frame, 1));
        deleteNodeAction = action("Delete", null, () -> deleteSelectedNode(frame));
        specialKeyModeAction = action("Send Special Keys To Server", KeyStroke.getKeyStroke('K', InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK), () -> selectedSession().ifPresent(session -> {
            session.terminalPanel.setSpecialKeysSentToServer(!session.terminalPanel.specialKeysSentToServer());
            specialKeyModeAction.putValue(Action.SELECTED_KEY, session.terminalPanel.specialKeysSentToServer());
            updateStatus(session);
        }));
    }

    /**
     * Coordinates the action helper behavior for the surrounding workflow.
     */
    private Action action(String name, KeyStroke accelerator, Runnable runnable) {
        AbstractAction action = new AbstractAction(name) {

            /**
             * {@inheritDoc}
             */
            @Override
            public void actionPerformed(java.awt.event.ActionEvent event) {
                if (isAcceleratorEvent(event) && shouldReserveAcceleratorForTerminal()) {
                    return;
                }
                runnable.run();
            }
        };
        if (accelerator != null) {
            action.putValue(Action.ACCELERATOR_KEY, accelerator);
        }
        return action;
    }

    private boolean isAcceleratorEvent(java.awt.event.ActionEvent event) {
        return event.getModifiers() != 0;
    }

    /**
     * Returns whether should reserve accelerator for terminal is true for the current state.
     */
    private boolean shouldReserveAcceleratorForTerminal() {
        Component focusOwner = KeyboardFocusManager.getCurrentKeyboardFocusManager()
                                                   .getFocusOwner();
        if (focusOwner == null) {
            return false;
        }
        return selectedSession().filter(session -> session.terminalPanel.specialKeysSentToServer())
                                .filter(session -> SwingUtilities.isDescendingFrom(focusOwner, session.terminalPanel) || focusOwner == session.terminalPanel)
                                .isPresent();
    }

    /**
     * Shows the show command editor UI or diagnostic view.
     */
    private void showCommandEditor(JFrame frame) {
        log.info("Command editor requested");
        if (commandEditorDialog == null) {
            commandEditorDialog = new CommandEditorDialog(frame, text -> selectedSession().ifPresent(session -> session.terminalPanel.emitPasteText(text)));
        }
        commandEditorDialog.showEditor();
    }

    /**
     * Shows the show command editor UI or diagnostic view.
     */
    private void showCommandEditor(JFrame frame, String text) {
        log.info("Command editor requested with initial text lineCount={} characterCount={}", lineCount(text), text == null ? 0 : text.length());
        if (commandEditorDialog == null) {
            commandEditorDialog = new CommandEditorDialog(frame, commandText -> selectedSession().ifPresent(session -> session.terminalPanel.emitPasteText(commandText)));
        }
        commandEditorDialog.showEditor(text);
    }

    /**
     * Coordinates the review paste helper behavior for the surrounding workflow.
     */
    private Optional<PasteInspectionAction> reviewPaste(JFrame frame, TerminalPasteReviewRequest request) {
        log.info("Paste inspection review requested findingCount={} characterCount={}", request.inspectionResult()
                                                                                               .findings()
                                                                                               .size(), request.text()
                                                                                                               .length());
        List<String> findingLines = request.inspectionResult()
                                           .findings()
                                           .stream()
                                           .map(PasteInspectionFinding::explanation)
                                           .distinct()
                                           .toList();
        String message = "Review paste before sending it to the terminal." + System.lineSeparator() + System.lineSeparator() + String.join(System.lineSeparator(), findingLines);
        Object[] options = { "Cancel", "Paste", "Strip final newline", "Paste line by line", "Open in editor" };
        int choice = JOptionPane.showOptionDialog(frame, message, "Review Paste", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[0]);
        Optional<PasteInspectionAction> action = switch (choice) {
            case 1 -> Optional.of(PasteInspectionAction.PASTE_AS_IS);
            case 2 -> Optional.of(PasteInspectionAction.STRIP_FINAL_NEWLINE);
            case 3 -> Optional.of(PasteInspectionAction.PASTE_LINE_BY_LINE);
            case 4 -> {
                showCommandEditor(frame, request.text());
                yield Optional.of(PasteInspectionAction.OPEN_IN_COMMAND_EDITOR);
            }
            default -> Optional.of(PasteInspectionAction.CANCEL);
        };
        log.info("Paste inspection review completed action={}", action.orElse(PasteInspectionAction.CANCEL));
        return action;
    }

    /**
     * Shows the show input sequences UI or diagnostic view.
     */
    private void showInputSequences(JFrame frame) {
        log.info("Input sequences requested");
        if (inputSequenceDialog == null) {
            inputSequenceDialog = new InputSequenceDialog(frame, settings.inputSequences(), sequences -> saveInputSequences(frame, sequences), text -> selectedSession().ifPresent(session -> session.coordinator.replayInputSequence(text)));
        }
        inputSequenceDialog.showDialog();
    }

    /**
     * Persists the save input sequences state from the current view.
     */
    private void saveInputSequences(JFrame frame, List<InputSequence> sequences) {
        try {
            settings = settings.withInputSequences(sequences);
            settingsStore.save(settings);
            log.info("Input sequences saved sequenceCount={}", sequences.size());
        } catch (IOException exception) {
            log.warn("Unable to save input sequences", exception);
            JOptionPane.showMessageDialog(frame, exception.getMessage(), "Settings Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Converts the current state into the toggle presentation mode representation.
     */
    private void togglePresentationMode() {
        if (PresentationWindow.isPresenting()) {
            log.info("Presentation mode toggle requested: stop");
            PresentationWindow.stopPresenting();
            stopPresentationControls();
            return;
        }
        log.info("Presentation mode toggle requested: start");
        selectedSession().ifPresent(session -> {
            presentingSession = session;
            PresentationKeystrokeMode initialMode = settings.presentationSettings()
                                                            .showSpecialKeys() ? PresentationKeystrokeMode.SPECIAL_ONLY : PresentationKeystrokeMode.NONE;
            session.terminalPanel.setPresentationKeystrokeMode(initialMode);
            updatePresentationPalette(initialMode);
            PresentationWindow.present(session.title, session.presentationTitle, settings.presentationSettings(), session.terminalPanel, () -> {
                presentationModeAction.putValue(Action.SELECTED_KEY, false);
                stopPresentationControls();
            });
            refreshActionState();
        });
    }

    /**
     * Coordinates the stop presentation controls helper behavior for the surrounding workflow.
     */
    private void stopPresentationControls() {
        if (presentingSession != null) {
            presentingSession.terminalPanel.setPresentationKeystrokeMode(PresentationKeystrokeMode.NONE);
        }
        presentingSession = null;
        if (presentationPalette != null) {
            presentationPalette.setVisible(false);
            presentationPalette.revalidate();
            presentationPalette.repaint();
        }
        log.debug("Presentation controls hidden");
    }

    /**
     * Coordinates the set presentation keystroke mode helper behavior for the surrounding workflow.
     */
    private void setPresentationKeystrokeMode(PresentationKeystrokeMode mode) {
        ActiveSessionNode session = presentingSession;
        if (session == null) {
            return;
        }
        session.terminalPanel.setPresentationKeystrokeMode(mode);
        updatePresentationPalette(mode);
        log.info("Presentation keystroke mode selected sessionId={} title={} mode={}", session.id, session.title, mode);
    }

    /**
     * Updates the update presentation palette state from the latest inputs.
     */
    private void updatePresentationPalette(PresentationKeystrokeMode mode) {
        if (presentationPalette == null) {
            return;
        }
        presentationPalette.setVisible(PresentationWindow.isPresenting() || presentingSession != null);
        presentationKeysOffButton.setSelected(mode == PresentationKeystrokeMode.NONE);
        presentationKeysSpecialButton.setSelected(mode == PresentationKeystrokeMode.SPECIAL_ONLY);
        presentationKeysFollowingButton.setSelected(mode == PresentationKeystrokeMode.SPECIAL_AND_FOLLOWING);
        presentationPalette.revalidate();
        presentationPalette.repaint();
    }

    /**
     * Shows the show selected node UI or diagnostic view.
     */
    private void showSelectedNode(JFrame frame) {
        Object selected = selectedUserObject().orElse(null);
        mainPanel.removeAll();
        if (selected instanceof GroupNode groupNode) {
            log.debug("Connection tree selection changed nodeType=group name={} id={}", groupNode.name, groupNode.id);
            mcpSessionRegistry.select("");
            recordSelectedSession("");
            mainPanel.add(groupNode.persisted ? groupPanel(frame, groupNode) : virtualGroupPanel(groupNode), BorderLayout.CENTER);
            statusLabel.setText("GROUP: " + groupNode.name);
        } else if (selected instanceof ApplicationNode applicationNode) {
            log.debug("Connection tree selection changed nodeType=application name={}", applicationNode.name);
            mcpSessionRegistry.select("");
            recordSelectedSession("");
            mainPanel.add(applicationPanel(frame, applicationNode), BorderLayout.CENTER);
            statusLabel.setText("APPLICATION: " + applicationNode.name);
        } else if (selected instanceof ServerNode serverNode) {
            log.debug("Connection tree selection changed nodeType=server name={} host={} port={}", serverNode.profile.name(), serverNode.profile.host(), serverNode.profile.port());
            mcpSessionRegistry.select("");
            recordSelectedSession("");
            mainPanel.add(serverNode.persisted ? serverPanel(frame, serverNode) : virtualServerPanel(frame, serverNode), BorderLayout.CENTER);
            statusLabel.setText("SERVER: " + serverNode.profile.name());
        } else if (selected instanceof ActiveSessionNode sessionNode) {
            log.debug("Connection tree selection changed nodeType=session title={} sessionId={}", sessionNode.title, sessionNode.id);
            mainPanel.add(sessionNode.terminalPanel, BorderLayout.CENTER);
            sessionNode.terminalPanel.requestFocusInWindow();
            updateStatus(sessionNode);
            mcpSessionRegistry.select(sessionNode.id);
            recordSelectedSession(sessionNode.id);
        }
        mainPanel.revalidate();
        mainPanel.repaint();
        refreshActionState();
    }

    private JComponent applicationPanel(JFrame frame, ApplicationNode applicationNode) {
        JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
        panel.add(new JLabel("Application"), "");
        panel.add(new JLabel(applicationNode.name), "growx, wrap");
        panel.add(new JLabel("Sources"), "");
        panel.add(new JLabel(Integer.toString(rootTreeNode.getChildCount())), "growx, wrap");
        JButton preferencesButton = new JButton("Application Preferences");
        preferencesButton.addActionListener(event -> showPreferencesDialog(frame));
        panel.add(preferencesButton, "skip, right");
        return panel;
    }

    /**
     * Coordinates the group panel helper behavior for the surrounding workflow.
     */
    private JComponent groupPanel(JFrame frame, GroupNode groupNode) {
        ConfigurationEditorContext context = new ConfigurationEditorContext(frame, groupTarget(groupNode), new MainWindowConfigurationTabModel(frame, groupNode, null));
        return configurationPanelAssembler.assemble(context);
    }

    private JComponent virtualGroupPanel(GroupNode groupNode) {
        ConfigurationEditorContext context = new ConfigurationEditorContext(null, virtualGroupTarget(groupNode), new MainWindowConfigurationTabModel(null, groupNode, null));
        return configurationPanelAssembler.assemble(context);
    }

    /**
     * Coordinates the group main panel helper behavior for the surrounding workflow.
     */
    private JPanel groupMainPanel(JFrame frame, GroupNode groupNode) {
        JTextField nameField = new JTextField(groupNode.name, 30);
        JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
        panel.add(new JLabel("Group name"), "");
        panel.add(nameField, "growx, wrap");
        JButton saveButton = new JButton("Save");
        saveButton.addActionListener(event -> {
            String name = nameField.getText()
                                   .trim();
            if (name.isEmpty()) {
                log.warn("Connection group save rejected: name is blank groupId={}", groupNode.id);
                JOptionPane.showMessageDialog(frame, "Group name is required.", "Validation Error", JOptionPane.ERROR_MESSAGE);
                return;
            }
            groupNode.name = name;
            selectedTreeNode().ifPresent(treeModel::nodeChanged);
            log.info("Connection group saved groupId={} name={}", groupNode.id, groupNode.name);
            saveSettings(frame);
        });
        panel.add(saveButton, "skip, right");
        return panel;
    }

    /**
     * Coordinates the group authentication panel helper behavior for the surrounding workflow.
     */
    private JPanel groupAuthenticationPanel(JFrame frame, GroupNode groupNode) {
        JComboBox<SavedServerAuthentication> authenticationBox = nullableCombo(SavedServerAuthentication.values(), groupNode.authenticationSettings.authentication());
        JTextField keyField = new JTextField(groupNode.authenticationSettings.privateKeyFile(), 18);
        JPanel keyPanel = fileFieldPanel(frame, keyField);
        authenticationBox.addActionListener(event -> keyPanel.setVisible(authenticationBox.getSelectedItem() == SavedServerAuthentication.PUBLIC_KEY));
        keyPanel.setVisible(authenticationBox.getSelectedItem() == SavedServerAuthentication.PUBLIC_KEY);
        JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]8[]", ""));
        addInheritedRow(panel, "Authentication", authenticationBox, "Application default: PASSWORD", () -> authenticationBox.setSelectedItem(null));
        addInheritedRow(panel, "Private key file", keyPanel, "Application default: none", () -> keyField.setText(""));
        JButton saveButton = new JButton("Save");
        saveButton.addActionListener(event -> {
            groupNode.authenticationSettings = new InheritableAuthenticationSettings(selectedNullable(authenticationBox), keyField.getText()
                                                                                                                                  .trim());
            log.info("Connection group authentication settings saved groupId={} authentication={}", groupNode.id, groupNode.authenticationSettings.authentication());
            saveSettings(frame);
        });
        panel.add(saveButton, "skip, right");
        return panel;
    }

    /**
     * Coordinates the group visual panel helper behavior for the surrounding workflow.
     */
    private JPanel groupVisualPanel(JFrame frame, GroupNode groupNode) {
        return terminalVisualPanel(frame, groupNode.terminalPreferences, ancestorTerminalPreferences(groupNode), preferences -> groupNode.terminalPreferences = preferences);
    }

    /**
     * Coordinates the group shell integration panel helper behavior for the surrounding workflow.
     */
    private JPanel groupShellIntegrationPanel(JFrame frame, GroupNode groupNode) {
        return terminalShellIntegrationPanel(frame, groupNode.terminalPreferences, ancestorTerminalPreferences(groupNode), preferences -> groupNode.terminalPreferences = preferences);
    }

    /**
     * Coordinates the server panel helper behavior for the surrounding workflow.
     */
    private JTabbedPane serverPanel(JFrame frame, ServerNode serverNode) {
        ConfigurationEditorContext context = new ConfigurationEditorContext(frame, serverTarget(serverNode), new MainWindowConfigurationTabModel(frame, null, serverNode));
        return configurationPanelAssembler.assemble(context);
    }

    private JTabbedPane virtualServerPanel(JFrame frame, ServerNode serverNode) {
        ConfigurationEditorContext context = new ConfigurationEditorContext(frame, serverTarget(serverNode), new MainWindowConfigurationTabModel(frame, null, serverNode));
        return configurationPanelAssembler.assemble(context);
    }

    private ConfigurationTarget groupTarget(GroupNode groupNode) {
        return new ConfigurationTarget(ConfigurationScope.INTERNAL_GROUP, "internal", groupNode.id, groupNode.name, Set.of(ConfigurationEditCapability.GROUP_SETTINGS, ConfigurationEditCapability.AUDATTY_OVERLAY_SETTINGS));
    }

    private ConfigurationTarget virtualGroupTarget(GroupNode groupNode) {
        return new ConfigurationTarget(ConfigurationScope.VIRTUAL_GROUP, groupNode.id, groupNode.id, groupNode.name, Set.of());
    }

    private ConfigurationTarget serverTarget(ServerNode serverNode) {
        return new ConfigurationTarget(serverNode.persisted ? ConfigurationScope.INTERNAL_SERVER : ConfigurationScope.VIRTUAL_SERVER, serverNode.sourceId, serverNode.profile.id(), serverNode.profile.name(), serverNode.persisted ? Set.of(ConfigurationEditCapability.SERVER_CONNECTION_FIELDS, ConfigurationEditCapability.AUDATTY_OVERLAY_SETTINGS) : Set.of(ConfigurationEditCapability.AUDATTY_OVERLAY_SETTINGS));
    }

    /**
     * Coordinates the server main panel helper behavior for the surrounding workflow.
     */
    private JPanel serverMainPanel(JFrame frame, ServerNode serverNode) {
        JComboBox<McpAccessPreset> mcpAccessPreset = new JComboBox<>(McpAccessPreset.values());
        mcpAccessPreset.setSelectedItem(serverNode.profile.mcpAccessPreset());
        JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
        panel.add(new JLabel("Saved server"), "");
        panel.add(new JLabel(serverNode.profile.name()), "growx, wrap");
        panel.add(new JLabel("Endpoint"), "");
        panel.add(new JLabel(serverNode.profile.username() + "@" + serverNode.profile.host() + ":" + serverNode.profile.port()), "growx, wrap");
        panel.add(new JLabel("MCP access"), "");
        panel.add(mcpAccessPreset, "growx, wrap");
        JButton connectButton = new JButton("Open Session");
        connectButton.addActionListener(event -> openSession(frame, serverNode));
        JButton sftpButton = new JButton("SFTP Transfer");
        sftpButton.addActionListener(event -> openSftpTransfer(frame, serverNode));
        JButton saveButton = new JButton("Save");
        saveButton.addActionListener(event -> {
            SavedServerProfile old = serverNode.profile;
            serverNode.profile = new SavedServerProfile(old.id(), old.name(), old.host(), old.port(), old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), old.presentationTitle(), old.terminalPreferences(), (McpAccessPreset) mcpAccessPreset.getSelectedItem(), old.antiIdleSettings(), old.keepaliveSettings(), old.portForwardingRules());
            log.info("Saved server main settings saved serverId={} name={} mcpAccessPreset={}", serverNode.profile.id(), serverNode.profile.name(), serverNode.profile.mcpAccessPreset());
            saveSettings(frame);
        });
        panel.add(connectButton, "skip, split 3, right");
        panel.add(sftpButton, "right");
        panel.add(saveButton, "right");
        return panel;
    }

    /**
     * Coordinates the server presentation panel helper behavior for the surrounding workflow.
     */
    private JPanel serverPresentationPanel(JFrame frame, ServerNode serverNode) {
        JTextField presentationTitleField = new JTextField(serverNode.profile.presentationTitle(), 30);
        JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
        panel.add(new JLabel("Presentation title"), "");
        panel.add(presentationTitleField, "growx, wrap");
        JButton saveButton = new JButton("Save");
        saveButton.addActionListener(event -> {
            SavedServerProfile old = serverNode.profile;
            serverNode.profile = new SavedServerProfile(old.id(), old.name(), old.host(), old.port(), old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), presentationTitleField.getText()
                                                                                                                                                                                                              .trim(), old.terminalPreferences(), old.mcpAccessPreset(), old.antiIdleSettings(), old.keepaliveSettings(), old.portForwardingRules());
            log.info("Saved server presentation settings saved serverId={} name={} hasTitle={}", serverNode.profile.id(), serverNode.profile.name(), !serverNode.profile.presentationTitle()
                                                                                                                                                                        .isBlank());
            saveSettings(frame);
        });
        panel.add(saveButton, "skip, right");
        return panel;
    }

    /**
     * Coordinates the server connection panel helper behavior for the surrounding workflow.
     */
    private JPanel serverConnectionPanel(JFrame frame, ServerNode serverNode) {
        SavedServerProfile profile = serverNode.profile;
        JTextField nameField = new JTextField(profile.name(), 24);
        JTextField hostField = new JTextField(profile.host(), 24);
        JTextField portField = new JTextField(Integer.toString(profile.port()), 8);
        JTextField userField = new JTextField(profile.username(), 24);
        JTextField startupField = new JTextField(profile.startupCommand(), 24);

        JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
        panel.add(new JLabel("Name"), "");
        panel.add(nameField, "growx, wrap");
        panel.add(new JLabel("Host"), "");
        panel.add(hostField, "growx, wrap");
        panel.add(new JLabel("Port"), "");
        panel.add(portField, "growx, wrap");
        panel.add(new JLabel("Username"), "");
        panel.add(userField, "growx, wrap");
        panel.add(new JLabel("Startup command"), "");
        panel.add(startupField, "growx, wrap");
        JButton saveButton = new JButton("Save");
        saveButton.addActionListener(event -> {
            try {
                serverNode.profile = new SavedServerProfile(profile.id(), nameField.getText()
                                                                                   .trim(), hostField.getText()
                                                                                                     .trim(), Integer.parseInt(portField.getText()
                                                                                                                                        .trim()), userField.getText()
                                                                                                                                                           .trim(), profile.authentication(), profile.privateKeyFile(), startupField.getText()
                                                                                                                                                                                                                                    .trim(), profile.presentationTitle(), profile.terminalPreferences(), profile.mcpAccessPreset(), profile.antiIdleSettings(), profile.keepaliveSettings(), profile.portForwardingRules());
                selectedTreeNode().ifPresent(treeModel::nodeChanged);
                log.info("Saved server connection settings saved serverId={} name={} host={} port={} username={}", serverNode.profile.id(), serverNode.profile.name(), serverNode.profile.host(), serverNode.profile.port(), serverNode.profile.username());
                saveSettings(frame);
                showSelectedNode(frame);
            } catch (RuntimeException exception) {
                log.warn("Saved server connection settings validation failed serverId={}", profile.id(), exception);
                JOptionPane.showMessageDialog(frame, exception.getMessage(), "Validation Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        panel.add(saveButton, "skip, right");
        return panel;
    }

    /**
     * Coordinates the server authentication panel helper behavior for the surrounding workflow.
     */
    private JPanel serverAuthenticationPanel(JFrame frame, ServerNode serverNode) {
        SavedServerProfile profile = serverNode.profile;
        EffectiveConnectionSettings ancestor = ancestorEffectiveSettings(serverNode);
        JComboBox<SavedServerAuthentication> authenticationBox = nullableCombo(SavedServerAuthentication.values(), profile.authentication());
        JTextField keyField = new JTextField(profile.privateKeyFile(), 24);
        JPanel keyPanel = fileFieldPanel(frame, keyField);
        Runnable updateVisibility = () -> keyPanel.setVisible(selectedAuthentication(authenticationBox, ancestor) == SavedServerAuthentication.PUBLIC_KEY);
        authenticationBox.addActionListener(event -> {
            updateVisibility.run();
            keyPanel.getParent()
                    .revalidate();
            keyPanel.getParent()
                    .repaint();
        });
        updateVisibility.run();

        JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]8[]", ""));
        addInheritedRow(panel, "Authentication", authenticationBox, "Ancestor value: " + ancestor.authentication(), () -> {
            authenticationBox.setSelectedItem(null);
            updateVisibility.run();
        });
        addInheritedRow(panel, "Private key file", keyPanel, ancestor.privateKeyFile()
                                                                     .isBlank() ? "Ancestor value: none" : "Ancestor value: " + ancestor.privateKeyFile(), () -> keyField.setText(""));
        JButton saveButton = new JButton("Save");
        saveButton.addActionListener(event -> {
            try {
                SavedServerProfile old = serverNode.profile;
                serverNode.profile = new SavedServerProfile(old.id(), old.name(), old.host(), old.port(), old.username(), selectedNullable(authenticationBox), keyField.getText()
                                                                                                                                                                       .trim(), old.startupCommand(), old.presentationTitle(), old.terminalPreferences(), old.mcpAccessPreset(), old.antiIdleSettings(), old.keepaliveSettings(), old.portForwardingRules());
                selectedTreeNode().ifPresent(treeModel::nodeChanged);
                log.info("Saved server authentication settings saved serverId={} name={} authentication={}", serverNode.profile.id(), serverNode.profile.name(), serverNode.profile.authentication());
                saveSettings(frame);
                showSelectedNode(frame);
            } catch (RuntimeException exception) {
                log.warn("Saved server authentication settings validation failed serverId={}", profile.id(), exception);
                JOptionPane.showMessageDialog(frame, exception.getMessage(), "Validation Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        panel.add(saveButton, "skip, right");
        return panel;
    }

    /**
     * Coordinates the server network panel helper behavior for the surrounding workflow.
     */
    private JPanel serverNetworkPanel(JFrame frame, ServerNode serverNode) {
        SshKeepaliveSettings keepalive = serverNode.profile.keepaliveSettings();
        JCheckBox keepaliveEnabledBox = new JCheckBox();
        keepaliveEnabledBox.setSelected(keepalive.enabled());
        JSpinner keepaliveIntervalSpinner = new JSpinner(new SpinnerNumberModel(keepalive.intervalSeconds(), 1, 86_400, 30));
        JTextArea forwardingRules = new JTextArea(6, 48);
        forwardingRules.setText(PortForwardingRuleLineCodec.format(serverNode.profile.portForwardingRules()));

        JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
        panel.add(new JLabel("SSH keepalive"), "");
        panel.add(keepaliveEnabledBox, "growx, wrap");
        panel.add(new JLabel("Keepalive interval seconds"), "");
        panel.add(keepaliveIntervalSpinner, "growx, wrap");
        panel.add(new JLabel("Forwarding rules"), "top");
        panel.add(new JScrollPane(forwardingRules), "growx, wrap");
        panel.add(new JLabel("Note"), "");
        panel.add(new JLabel("Forwarding syntax: LOCAL ENABLED name bindHost bindPort targetHost targetPort; DYNAMIC ENABLED name bindHost bindPort."), "growx, wrap");
        JButton saveButton = new JButton("Save");
        saveButton.addActionListener(event -> {
            try {
                SavedServerProfile old = serverNode.profile;
                serverNode.profile = new SavedServerProfile(old.id(), old.name(), old.host(), old.port(), old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), old.presentationTitle(), old.terminalPreferences(), old.mcpAccessPreset(), old.antiIdleSettings(), new SshKeepaliveSettings(keepaliveEnabledBox.isSelected(), ((Number) keepaliveIntervalSpinner.getValue()).intValue()), PortForwardingRuleLineCodec.parse(forwardingRules.getText()));
                log.info("Saved server network settings saved serverId={} name={} keepaliveEnabled={} forwardingRuleCount={}", serverNode.profile.id(), serverNode.profile.name(), serverNode.profile.keepaliveSettings()
                                                                                                                                                                                                     .enabled(), serverNode.profile.portForwardingRules()
                                                                                                                                                                                                                                   .size());
                saveSettings(frame);
            } catch (RuntimeException exception) {
                log.warn("Saved server network settings validation failed serverId={}", serverNode.profile.id(), exception);
                JOptionPane.showMessageDialog(frame, exception.getMessage(), "Validation Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        panel.add(saveButton, "skip, right");
        return panel;
    }

    /**
     * Coordinates the server shell integration panel helper behavior for the surrounding workflow.
     */
    private JPanel serverShellIntegrationPanel(JFrame frame, ServerNode serverNode) {
        AntiIdleSettings antiIdle = serverNode.profile.antiIdleSettings();
        JComboBox<PastePolicy> pasteBox = nullableCombo(PastePolicy.values(), serverNode.profile.terminalPreferences()
                                                                                                .pastePolicy());
        TerminalPreferences ancestor = ancestorTerminalPreferences(serverNode);
        JCheckBox enabledBox = new JCheckBox();
        enabledBox.setSelected(antiIdle.enabled());
        JSpinner intervalSpinner = new JSpinner(new SpinnerNumberModel(antiIdle.intervalSeconds(), 1, 86_400, 30));
        JTextField sequenceField = new JTextField(antiIdle.sequence(), 24);

        JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
        addInheritedRow(panel, "Paste policy", pasteBox, "Ancestor value: " + ancestor.pastePolicy(), () -> pasteBox.setSelectedItem(null));
        panel.add(new JLabel("Shell anti-idle"), "");
        panel.add(enabledBox, "growx, wrap");
        panel.add(new JLabel("Interval seconds"), "");
        panel.add(intervalSpinner, "growx, wrap");
        panel.add(new JLabel("Sequence"), "");
        panel.add(sequenceField, "growx, wrap");
        panel.add(new JLabel("Note"), "");
        panel.add(new JLabel("Shell anti-idle sends text to the remote shell and is not SSH keepalive."), "growx, wrap");
        JButton saveButton = new JButton("Save");
        saveButton.addActionListener(event -> {
            SavedServerProfile old = serverNode.profile;
            InheritableTerminalPreferences oldPreferences = old.terminalPreferences();
            InheritableTerminalPreferences updatedPreferences = new InheritableTerminalPreferences(oldPreferences.fontFamily(), oldPreferences.fontSize(), oldPreferences.theme(), oldPreferences.cursorStyle(), oldPreferences.fontRenderingMode(), oldPreferences.scrollbackSize(), selectedNullable(pasteBox), oldPreferences.borderColor(), oldPreferences.borderSize(), oldPreferences.tintColor(), oldPreferences.tintStrength(), oldPreferences.parserPluginId());
            serverNode.profile = new SavedServerProfile(old.id(), old.name(), old.host(), old.port(), old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), old.presentationTitle(), updatedPreferences, old.mcpAccessPreset(), new AntiIdleSettings(enabledBox.isSelected(), ((Number) intervalSpinner.getValue()).intValue(), sequenceField.getText()), old.keepaliveSettings(), old.portForwardingRules());
            log.info("Saved server shell integration settings saved serverId={} name={} antiIdleEnabled={} pastePolicy={}", serverNode.profile.id(), serverNode.profile.name(), serverNode.profile.antiIdleSettings()
                                                                                                                                                                                                  .enabled(), serverNode.profile.terminalPreferences()
                                                                                                                                                                                                                                .pastePolicy());
            saveSettings(frame);
        });
        panel.add(saveButton, "skip, right");
        return panel;
    }

    /**
     * Coordinates the terminal visual panel helper behavior for the surrounding workflow.
     */
    private JPanel terminalVisualPanel(JFrame frame, ServerNode serverNode) {
        SavedServerProfile profile = serverNode.profile;
        return terminalVisualPanel(frame, profile.terminalPreferences(), ancestorTerminalPreferences(serverNode), updated -> {
            SavedServerProfile old = serverNode.profile;
            serverNode.profile = new SavedServerProfile(old.id(), old.name(), old.host(), old.port(), old.username(), old.authentication(), old.privateKeyFile(), old.startupCommand(), old.presentationTitle(), updated, old.mcpAccessPreset(), old.antiIdleSettings(), old.keepaliveSettings(), old.portForwardingRules());
        });
    }

    private JPanel terminalVisualPanel(JFrame frame, InheritableTerminalPreferences preferences, TerminalPreferences ancestor, Consumer<InheritableTerminalPreferences> saveConsumer) {
        JTextField fontField = new JTextField(nullToEmpty(preferences.fontFamily()), 18);
        JTextField fontSizeField = new JTextField(preferences.fontSize() == null ? "" : preferences.fontSize()
                                                                                                   .toString(), 8);
        JComboBox<TerminalThemeName> themeBox = nullableCombo(TerminalThemeName.values(), preferences.theme());
        JComboBox<CursorStyle> cursorBox = nullableCombo(CursorStyle.values(), preferences.cursorStyle());
        JComboBox<FontRenderingMode> fontRenderingBox = nullableCombo(FontRenderingMode.values(), preferences.fontRenderingMode());
        JTextField scrollbackField = new JTextField(preferences.scrollbackSize() == null ? "" : preferences.scrollbackSize()
                                                                                                           .toString(), 8);
        JTextField borderColorField = new JTextField(nullToEmpty(preferences.borderColor()), 8);
        JTextField borderSizeField = new JTextField(preferences.borderSize() == null ? "" : preferences.borderSize()
                                                                                                       .toString(), 8);
        JTextField tintColorField = new JTextField(nullToEmpty(preferences.tintColor()), 8);
        JTextField tintStrengthField = new JTextField(preferences.tintStrength() == null ? "" : preferences.tintStrength()
                                                                                                           .toString(), 8);
        JSlider tintStrengthSlider = new JSlider(0, 100, preferences.tintStrength() == null ? 0 : preferences.tintStrength());
        tintStrengthSlider.setMajorTickSpacing(50);
        tintStrengthSlider.setPaintTicks(true);
        tintStrengthSlider.setPaintLabels(true);
        VisualPreview visualPreview = new VisualPreview(ancestor, fontField, fontSizeField, themeBox, fontRenderingBox, borderColorField, borderSizeField, tintColorField, tintStrengthField);
        tintStrengthSlider.addChangeListener(event -> {
            tintStrengthField.setText(Integer.toString(tintStrengthSlider.getValue()));
            visualPreview.repaint();
        });
        List<JTextField> previewFields = List.of(fontField, fontSizeField, borderColorField, borderSizeField, tintColorField, tintStrengthField);
        previewFields.forEach(field -> field.getDocument()
                                            .addDocumentListener((SimpleDocumentListener) visualPreview::repaint));
        themeBox.addActionListener(event -> visualPreview.repaint());
        cursorBox.addActionListener(event -> visualPreview.repaint());
        fontRenderingBox.addActionListener(event -> visualPreview.repaint());
        tintStrengthField.getDocument()
                         .addDocumentListener((SimpleDocumentListener) () -> {
                             Integer value = optionalIntegerOrNull(tintStrengthField.getText());
                             if (value != null && value >= 0 && value <= 100 && tintStrengthSlider.getValue() != value) {
                                 tintStrengthSlider.setValue(value);
                             }
                             visualPreview.repaint();
                         });

        TerminalPreferences effective = preferences.applyTo(ancestor);
        JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]8[]", ""));
        panel.add(new JLabel("Effective font"), "");
        panel.add(new JLabel(effective.fontFamily() + " " + effective.fontSize()), "growx, wrap 2");
        addInheritedRow(panel, "Font family", fontField, "Ancestor value: " + ancestor.fontFamily(), () -> fontField.setText(""));
        addInheritedRow(panel, "Font size", fontSizeField, "Ancestor value: " + ancestor.fontSize(), () -> fontSizeField.setText(""));
        addInheritedRow(panel, "Theme", themeBox, "Ancestor value: " + ancestor.theme(), () -> themeBox.setSelectedItem(null));
        addInheritedRow(panel, "Cursor", cursorBox, "Ancestor value: " + ancestor.cursorStyle(), () -> cursorBox.setSelectedItem(null));
        addInheritedRow(panel, "Font rendering", fontRenderingBox, "Ancestor value: " + ancestor.fontRenderingMode(), () -> fontRenderingBox.setSelectedItem(null));
        addInheritedRow(panel, "Scrollback", scrollbackField, "Ancestor value: " + ancestor.scrollbackSize(), () -> scrollbackField.setText(""));
        addInheritedRow(panel, "Border color", colorFieldPanel(frame, borderColorField), "Ancestor value: " + colorLabel(ancestor.borderColor()), () -> borderColorField.setText(""));
        addInheritedRow(panel, "Border size", borderSizeField, "Ancestor value: " + valueLabel(ancestor.borderSize()), () -> borderSizeField.setText(""));
        addInheritedRow(panel, "Tint color", colorFieldPanel(frame, tintColorField), "Ancestor value: " + colorLabel(ancestor.tintColor()), () -> tintColorField.setText(""));
        addInheritedRow(panel, "Tint strength", tintStrengthPanel(tintStrengthField, tintStrengthSlider), "Ancestor value: " + valueLabel(ancestor.tintStrength()), () -> {
            tintStrengthField.setText("");
            tintStrengthSlider.setValue(0);
        });
        panel.add(new JLabel("Preview"), "");
        panel.add(visualPreview, "growx, h 96!, wrap 2");
        JButton saveButton = new JButton("Save");
        saveButton.addActionListener(event -> {
            try {
                InheritableTerminalPreferences updated = new InheritableTerminalPreferences(blankToNull(fontField.getText()), optionalInteger(fontSizeField.getText()), selectedNullable(themeBox), selectedNullable(cursorBox), selectedNullable(fontRenderingBox), optionalInteger(scrollbackField.getText()), preferences.pastePolicy(), blankToNull(borderColorField.getText()), optionalInteger(borderSizeField.getText()), blankToNull(tintColorField.getText()), optionalInteger(tintStrengthField.getText()), preferences.parserPluginId());
                saveConsumer.accept(updated);
                log.info("Terminal visual settings saved fontFamily={} fontSize={} cursor={} rendering={}", updated.fontFamily(), updated.fontSize(), updated.cursorStyle(), updated.fontRenderingMode());
                saveSettings(frame);
                showSelectedNode(frame);
            } catch (RuntimeException exception) {
                log.warn("Terminal visual settings validation failed", exception);
                JOptionPane.showMessageDialog(frame, exception.getMessage(), "Validation Error", JOptionPane.ERROR_MESSAGE);
            }
        });
        panel.add(saveButton, "skip, right");
        return panel;
    }

    private JPanel terminalShellIntegrationPanel(JFrame frame, InheritableTerminalPreferences preferences, TerminalPreferences ancestor, Consumer<InheritableTerminalPreferences> saveConsumer) {
        JComboBox<PastePolicy> pasteBox = nullableCombo(PastePolicy.values(), preferences.pastePolicy());
        JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]8[]", ""));
        addInheritedRow(panel, "Paste policy", pasteBox, "Ancestor value: " + ancestor.pastePolicy(), () -> pasteBox.setSelectedItem(null));
        JButton saveButton = new JButton("Save");
        saveButton.addActionListener(event -> {
            InheritableTerminalPreferences updated = new InheritableTerminalPreferences(preferences.fontFamily(), preferences.fontSize(), preferences.theme(), preferences.cursorStyle(), preferences.fontRenderingMode(), preferences.scrollbackSize(), selectedNullable(pasteBox), preferences.borderColor(), preferences.borderSize(), preferences.tintColor(), preferences.tintStrength(), preferences.parserPluginId());
            saveConsumer.accept(updated);
            log.info("Terminal shell integration settings saved pastePolicy={}", updated.pastePolicy());
            saveSettings(frame);
            showSelectedNode(frame);
        });
        panel.add(saveButton, "skip, right");
        return panel;
    }

    /**
     * Coordinates the nullable combo helper behavior for the surrounding workflow.
     */
    private <T> JComboBox<T> nullableCombo(T[] values, T selected) {
        JComboBox<T> comboBox = new JComboBox<>();
        comboBox.addItem(null);
        for (T value : values) {
            comboBox.addItem(value);
        }
        comboBox.setSelectedItem(selected);
        return comboBox;
    }

    /**
     * Coordinates the add inherited row helper behavior for the surrounding workflow.
     */
    @SuppressWarnings("unchecked")
    private <T> T selectedNullable(JComboBox<T> comboBox) {
        return (T) comboBox.getSelectedItem();
    }

    private void addInheritedRow(JPanel panel, String label, JComponent component, String tooltip, Runnable clearAction) {
        JButton inheritButton = new JButton(new InheritIcon());
        inheritButton.setToolTipText(tooltip);
        inheritButton.setPreferredSize(new Dimension(24, 24));
        inheritButton.addActionListener(event -> clearAction.run());
        panel.add(new JLabel(label), "");
        panel.add(component, "growx");
        panel.add(inheritButton, "wrap");
    }

    /**
     * Coordinates the file field panel helper behavior for the surrounding workflow.
     */
    private JPanel fileFieldPanel(JFrame frame, JTextField field) {
        JPanel panel = new JPanel(new MigLayout("insets 0, fillx", "[grow][]", ""));
        JButton browseButton = new JButton("Browse");
        browseButton.addActionListener(event -> {
            JFileChooser chooser = new JFileChooser();
            if (!field.getText()
                      .isBlank()) {
                chooser.setSelectedFile(Path.of(field.getText())
                                            .toFile());
            }
            if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
                field.setText(chooser.getSelectedFile()
                                     .toString());
                log.debug("File selected from configuration chooser path={}", chooser.getSelectedFile()
                                                                                     .toPath());
            }
        });
        panel.add(field, "growx");
        panel.add(browseButton);
        return panel;
    }

    /**
     * Coordinates the color field panel helper behavior for the surrounding workflow.
     */
    private JPanel colorFieldPanel(JFrame frame, JTextField field) {
        JPanel panel = new JPanel(new MigLayout("insets 0, fillx", "[grow][]", ""));
        JButton chooseButton = new JButton("Choose");
        chooseButton.addActionListener(event -> {
            Color initial = parseColor(field.getText()).orElse(Color.BLACK);
            Color selected = JColorChooser.showDialog(frame, "Terminal Color", initial);
            if (selected != null) {
                field.setText(toHex(selected));
                log.debug("Color selected value={}", field.getText());
            }
        });
        panel.add(field, "growx");
        panel.add(chooseButton);
        return panel;
    }

    /**
     * Coordinates the tint strength panel helper behavior for the surrounding workflow.
     */
    private JPanel tintStrengthPanel(JTextField field, JSlider slider) {
        JPanel panel = new JPanel(new MigLayout("insets 0, fillx", "[][grow]", ""));
        field.setColumns(4);
        panel.add(field, "");
        panel.add(slider, "growx");
        return panel;
    }

    /**
     * Shows the show connect flow UI or diagnostic view.
     */
    private void showConnectFlow(JFrame frame) {
        log.info("Ad-hoc connect flow requested");
        try {
            ApplicationSettings current = settingsStore.load();
            new ConnectDialog().show(frame, current)
                               .ifPresent(parameters -> {
                                   try {
                                       settings = new ApplicationSettings(current.applicationName(), parameters.host(), parameters.port(), parameters.username(), privateKeyFile(parameters), current.scrollbackSize(), current.terminalPreferences(), current.configurationTree()
                                                                                                                                                                                                                                                              .withInternalRoot(toConnectionGroup((GroupNode) internalRootTreeNode.getUserObject(), internalRootTreeNode))
                                                                                                                                                                                                                                                              .withVirtualServerOverlays(virtualServerOverlays()), current.mcpSettings(), current.inputSequences(), current.presentationSettings(), current.sensitiveTextEntries());
                                       settingsStore.save(settings);
                                       log.debug("Remembered last ad-hoc connection target host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
                                   } catch (IOException exception) {
                                       log.warn("Unable to remember last ad-hoc connection target", exception);
                                   }
                                   log.info("Ad-hoc saved server node created host={} port={} username={}", parameters.host(), parameters.port(), parameters.username());
                                   ServerNode serverNode = new ServerNode(new SavedServerProfile(UUID.randomUUID()
                                                                                                     .toString(), parameters.host(), parameters.host(), parameters.port(), parameters.username(), authentication(parameters), privateKeyFile(parameters), "", "", InheritableTerminalPreferences.empty(), McpAccessPreset.OFF, AntiIdleSettings.disabled(), SshKeepaliveSettings.disabled(), List.of()), false);
                                   DefaultMutableTreeNode treeNode = new DefaultMutableTreeNode(serverNode);
                                   internalRootTreeNode.add(treeNode);
                                   treeModel.nodesWereInserted(internalRootTreeNode, new int[] { internalRootTreeNode.getIndex(treeNode) });
                                   openSession(frame, serverNode, Optional.of(parameters));
                               });
        } catch (IOException exception) {
            log.warn("Unable to load settings for ad-hoc connect flow", exception);
            JOptionPane.showMessageDialog(frame, exception.getMessage(), "Settings Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Coordinates the add group helper behavior for the surrounding workflow.
     */
    private void addGroup(JFrame frame) {
        selectedGroupTreeNode().ifPresent(parent -> {
            GroupNode group = new GroupNode(UUID.randomUUID()
                                                .toString(), "New Group", InheritableTerminalPreferences.empty(), InheritableAuthenticationSettings.empty());
            DefaultMutableTreeNode child = new DefaultMutableTreeNode(group);
            parent.add(child);
            treeModel.nodesWereInserted(parent, new int[] { parent.getIndex(child) });
            connectionTree.setSelectionPath(new TreePath(child.getPath()));
            log.info("Connection group added groupId={} name={}", group.id, group.name);
            saveSettings(frame);
        });
    }

    /**
     * Coordinates the add server helper behavior for the surrounding workflow.
     */
    private void addServer(JFrame frame) {
        selectedGroupTreeNode().ifPresent(parent -> {
            SavedServerProfile profile = SavedServerProfile.password("New Server", "localhost", 22, "");
            DefaultMutableTreeNode child = new DefaultMutableTreeNode(new ServerNode(profile, true));
            parent.add(child);
            treeModel.nodesWereInserted(parent, new int[] { parent.getIndex(child) });
            connectionTree.setSelectionPath(new TreePath(child.getPath()));
            log.info("Saved server added serverId={} name={} host={} port={}", profile.id(), profile.name(), profile.host(), profile.port());
            saveSettings(frame);
        });
    }

    /**
     * Coordinates the duplicate selected node helper behavior for the surrounding workflow.
     */
    private void duplicateSelectedNode(JFrame frame) {
        selectedTreeNode().ifPresent(node -> {
            if (isProtectedRootNode(node) || node.getUserObject() instanceof ActiveSessionNode) {
                return;
            }
            DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
            if (parent == null) {
                return;
            }
            DefaultMutableTreeNode duplicate = duplicatePersistedNode(node);
            parent.insert(duplicate, parent.getIndex(node) + 1);
            treeModel.nodesWereInserted(parent, new int[] { parent.getIndex(duplicate) });
            connectionTree.setSelectionPath(new TreePath(duplicate.getPath()));
            log.info("Connection tree node duplicated sourceType={} targetIndex={}", node.getUserObject()
                                                                                         .getClass()
                                                                                         .getSimpleName(), parent.getIndex(duplicate));
            saveSettings(frame);
        });
    }

    /**
     * Coordinates the duplicate persisted node helper behavior for the surrounding workflow.
     */
    private DefaultMutableTreeNode duplicatePersistedNode(DefaultMutableTreeNode node) {
        Object userObject = node.getUserObject();
        if (userObject instanceof GroupNode groupNode) {
            GroupNode copy = new GroupNode(UUID.randomUUID()
                                               .toString(), groupNode.name + " Copy", groupNode.terminalPreferences, groupNode.authenticationSettings);
            DefaultMutableTreeNode duplicate = new DefaultMutableTreeNode(copy);
            for (int i = 0; i < node.getChildCount(); i++) {
                DefaultMutableTreeNode child = (DefaultMutableTreeNode) node.getChildAt(i);
                if (!(child.getUserObject() instanceof ActiveSessionNode)) {
                    duplicate.add(duplicatePersistedNode(child));
                }
            }
            return duplicate;
        }
        if (userObject instanceof ServerNode serverNode) {
            SavedServerProfile profile = serverNode.profile;
            return new DefaultMutableTreeNode(new ServerNode(new SavedServerProfile(UUID.randomUUID()
                                                                                        .toString(), profile.name() + " Copy", profile.host(), profile.port(), profile.username(), profile.authentication(), profile.privateKeyFile(), profile.startupCommand(), profile.presentationTitle(), profile.terminalPreferences(), profile.mcpAccessPreset(), profile.antiIdleSettings(), profile.keepaliveSettings(), profile.portForwardingRules()), true));
        }
        throw new IllegalArgumentException("Unsupported node type");
    }

    /**
     * Coordinates the move selected node helper behavior for the surrounding workflow.
     */
    private void moveSelectedNode(JFrame frame, int direction) {
        selectedTreeNode().ifPresent(node -> {
            if (isProtectedRootNode(node) || node.getUserObject() instanceof ActiveSessionNode) {
                return;
            }
            DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
            if (parent == null) {
                return;
            }
            int index = parent.getIndex(node);
            int targetIndex = index + direction;
            if (targetIndex < 0 || targetIndex >= parent.getChildCount()) {
                return;
            }
            treeModel.removeNodeFromParent(node);
            parent.insert(node, targetIndex);
            treeModel.nodesWereInserted(parent, new int[] { targetIndex });
            connectionTree.setSelectionPath(new TreePath(node.getPath()));
            log.info("Connection tree node moved nodeType={} direction={} targetIndex={}", node.getUserObject()
                                                                                               .getClass()
                                                                                               .getSimpleName(), direction, targetIndex);
            saveSettings(frame);
        });
    }

    /**
     * Deletes the selected delete selected node state after validation.
     */
    private void deleteSelectedNode(JFrame frame) {
        selectedTreeNode().ifPresent(node -> {
            if (isProtectedRootNode(node)) {
                return;
            }
            Object userObject = node.getUserObject();
            if (userObject instanceof ActiveSessionNode session && !confirmClose(frame, session)) {
                log.debug("Connection tree node delete cancelled for active session sessionId={}", session.id);
                return;
            }
            if (!(userObject instanceof ActiveSessionNode) && hasActiveSessionDescendant(node)) {
                int result = JOptionPane.showConfirmDialog(frame, "Selected item contains active sessions. Close them and delete it?", "Confirm Delete", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (result != JOptionPane.YES_OPTION) {
                    log.debug("Connection tree node delete cancelled for node with active descendants");
                    return;
                }
                closeActiveSessionDescendants(node);
            }
            if (!(userObject instanceof ActiveSessionNode) && JOptionPane.showConfirmDialog(frame, "Delete selected item?", "Confirm Delete", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
                log.debug("Connection tree node delete cancelled");
                return;
            }
            log.info("Connection tree node deleted nodeType={}", userObject.getClass()
                                                                           .getSimpleName());
            treeModel.removeNodeFromParent(node);
            saveSettings(frame);
        });
    }

    private void openSession(JFrame frame, ServerNode serverNode) {
        openSession(frame, serverNode, Optional.empty());
    }

    /**
     * Opens the open session flow after validating prerequisites.
     */
    private void openSession(JFrame frame, ServerNode serverNode, Optional<SshConnectionParameters> explicitParameters) {
        log.info("Open SSH session requested serverId={} name={} explicitParameters={}", serverNode.profile.id(), serverNode.profile.name(), explicitParameters.isPresent());
        Optional<SshConnectionParameters> parameters = explicitParameters.isPresent() ? explicitParameters : connectionParameters(frame, serverNode);
        if (parameters.isEmpty()) {
            log.debug("Open SSH session cancelled before parameters were available serverId={} name={}", serverNode.profile.id(), serverNode.profile.name());
            return;
        }
        EffectiveConnectionSettings effective = effectiveSettings(serverNode);
        TerminalPanel terminalPanel = new TerminalPanel(new TerminalScreen(DEFAULT_TERMINAL_SIZE, DEFAULT_SCROLLBACK), TerminalParserPluginRegistry.defaults()
                                                                                                                                                   .select(effective.terminalPreferences()
                                                                                                                                                                    .parserPluginId()));
        terminalPanel.applyPreferences(toTerminalPanelPreferences(effective.terminalPreferences()));
        terminalPanel.setPastePolicyEvaluator(terminalFeaturePolicyService::decidePaste);
        terminalPanel.setPasteReviewer(request -> reviewPaste(frame, request));

        TerminalSessionCoordinator coordinator = new TerminalSessionCoordinator(terminalPanel, connector, terminalFeaturePolicyService);
        terminalPanel.setHyperlinkActivationHandler(activation -> activateHyperlink(frame, coordinator, activation));
        coordinator.setClipboardRequestHandler(request -> approveClipboardRequest(frame, request));
        ActiveSessionNode sessionNode = new ActiveSessionNode(UUID.randomUUID()
                                                                  .toString(), serverNode.profile.name(), serverNode.profile.presentationTitle(), terminalPanel, coordinator);
        log.info("SSH session node created sessionId={} title={} host={} port={} username={}", sessionNode.id, sessionNode.title, parameters.get()
                                                                                                                                            .host(), parameters.get()
                                                                                                                                                               .port(), parameters.get()
                                                                                                                                                                                  .username());
        coordinator.recordIdentity(new SessionIdentity(sessionNode.id, serverNode.profile.id(), sessionNode.title, parameters.get()
                                                                                                                             .host(), parameters.get()
                                                                                                                                                .port(), parameters.get()
                                                                                                                                                                   .username()));
        coordinator.recordSessionStarted(true);
        coordinator.recordParserPlugin(effective.terminalPreferences()
                                                .parserPluginId());
        SshTerminalIdentity terminalIdentity = connector.terminalIdentity();
        coordinator.recordTerminalIdentity(terminalIdentity.term(), terminalIdentity.environment()
                                                                                    .keySet()
                                                                                    .stream()
                                                                                    .sorted()
                                                                                    .toList());
        coordinator.recordFeaturePolicy(SessionFeaturePolicyState.conservative(effective.terminalPreferences()
                                                                                        .pastePolicy()
                                                                                        .name()));
        coordinator.recordSpecialKeyMode(terminalPanel.specialKeysSentToServer());
        mcpSessionRegistry.register(sessionNode.id, serverNode.profile.id(), sessionNode.title, parameters.get()
                                                                                                          .host(), parameters.get()
                                                                                                                             .port(), parameters.get()
                                                                                                                                                .username(), serverNode.profile.mcpAccessPreset());
        mcpSessionRegistry.updateSemanticStateSource(sessionNode.id, coordinator.semanticStateSource());
        mcpSessionRegistry.updateTerminalInputTarget(sessionNode.id, coordinator);
        coordinator.setStatusConsumer(status -> {
            sessionNode.status = status;
            mcpSessionRegistry.updateStatus(sessionNode.id, status.connectionState(), status.alternateScreen(), sessionNode.terminalPanel.specialKeysSentToServer());
            SwingUtilities.invokeLater(() -> {
                DefaultMutableTreeNode sessionTreeNode = findNode(sessionNode);
                if (sessionTreeNode != null) {
                    treeModel.nodeChanged(sessionTreeNode);
                }
                if (selectedSession().filter(session -> session == sessionNode)
                                     .isPresent()) {
                    updateStatus(sessionNode);
                    refreshActionState();
                }
            });
        });
        coordinator.setDiagnosticConsumer(diagnostic -> {
            log.warn("Session diagnostic shown title={} message={}", diagnostic.title(), diagnostic.message());
            JOptionPane.showMessageDialog(frame, diagnostic.message(), diagnostic.title(), JOptionPane.ERROR_MESSAGE);
        });
        terminalPanel.addSpecialKeyModeListener(sentToServer -> {
            coordinator.recordSpecialKeyMode(sentToServer);
            log.info("Special key routing changed sessionId={} sentToServer={}", sessionNode.id, sentToServer);
            mcpSessionRegistry.updateStatus(sessionNode.id, sessionNode.status.connectionState(), sessionNode.status.alternateScreen(), sentToServer);
            if (selectedSession().filter(session -> session == sessionNode)
                                 .isPresent()) {
                specialKeyModeAction.putValue(Action.SELECTED_KEY, sentToServer);
                updateStatus(sessionNode);
            }
        });

        DefaultMutableTreeNode serverTreeNode = findNode(serverNode);
        DefaultMutableTreeNode sessionTreeNode = new DefaultMutableTreeNode(sessionNode);
        serverTreeNode.add(sessionTreeNode);
        treeModel.nodesWereInserted(serverTreeNode, new int[] { serverTreeNode.getIndex(sessionTreeNode) });
        connectionTree.expandPath(new TreePath(serverTreeNode.getPath()));
        connectionTree.setSelectionPath(new TreePath(sessionTreeNode.getPath()));
        SwingUtilities.invokeLater(() -> {
            terminalPanel.currentTerminalSize();
            log.info("Connecting SSH session sessionId={} host={} port={} username={}", sessionNode.id, parameters.get()
                                                                                                                  .host(), parameters.get()
                                                                                                                                     .port(), parameters.get()
                                                                                                                                                        .username());
            coordinator.connect(parameters.get());
        });
    }

    /**
     * Coordinates the connection parameters helper behavior for the surrounding workflow.
     */
    private Optional<SshConnectionParameters> connectionParameters(JFrame frame, ServerNode serverNode) {
        SavedServerProfile profile = serverNode.profile;
        EffectiveConnectionSettings effective = effectiveSettings(serverNode);
        SshAuthentication authentication;
        if (effective.authentication() == SavedServerAuthentication.PUBLIC_KEY) {
            if (effective.privateKeyFile()
                         .isBlank()) {
                log.warn("Connection parameters rejected: private key file required serverId={} name={}", profile.id(), profile.name());
                JOptionPane.showMessageDialog(frame, "Private key file is required.", "Validation Error", JOptionPane.ERROR_MESSAGE);
                return Optional.empty();
            }
            authentication = new SshAuthentication.PublicKeyFile(Path.of(effective.privateKeyFile()));
        } else {
            Optional<char[]> password = SensitiveTextDialog.promptPassword(frame, "SSH Password", "Password for " + profile.username() + "@" + profile.host());
            if (password.isEmpty()) {
                log.debug("Connection parameters cancelled while requesting password serverId={} name={}", profile.id(), profile.name());
                return Optional.empty();
            }
            authentication = new SshAuthentication.Password(password.get());
        }
        log.debug("Connection parameters resolved serverId={} host={} port={} username={} authentication={}", profile.id(), profile.host(), profile.port(), profile.username(), authentication.getClass()
                                                                                                                                                                                              .getSimpleName());
        return Optional.of(new SshConnectionParameters(profile.host(), profile.port(), profile.username(), authentication, toSshAntiIdlePolicy(profile.antiIdleSettings()), toSshKeepalivePolicy(profile.keepaliveSettings()), toSshPortForwardingRules(profile.portForwardingRules())));
    }

    /**
     * Opens the open sftp transfer flow after validating prerequisites.
     */
    private void openSftpTransfer(JFrame frame, ServerNode serverNode) {
        log.info("Open SFTP transfer requested serverId={} name={} host={}", serverNode.profile.id(), serverNode.profile.name(), serverNode.profile.host());
        connectionParameters(frame, serverNode).ifPresent(parameters -> new SftpTransferDialog(sftpTransferService, activity -> recordSftpTransferActivity(serverNode, activity)).show(frame, parameters, sftpInitialDirectory(serverNode)));
    }

    /**
     * Returns whether activate hyperlink is true for the current state.
     */
    private boolean activateHyperlink(JFrame frame, TerminalSessionCoordinator coordinator, TerminalHyperlinkActivation activation) {
        Optional<URI> uri = hyperlinkUri(activation.uri());
        if (uri.isEmpty()) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.uri.invalid", activation);
            log.warn("Hyperlink activation denied: invalid URI rawUri={}", activation.uri());
            JOptionPane.showMessageDialog(frame, "The hyperlink target is not a valid HTTP or HTTPS URI.", "Hyperlink", JOptionPane.WARNING_MESSAGE);
            return true;
        }
        log.info("Hyperlink activation confirmation requested uri={}", uri.get());
        int result = JOptionPane.showConfirmDialog(frame, "Open hyperlink?\n\n" + uri.get(), "Open Hyperlink", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (result != JOptionPane.YES_OPTION) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.open.cancelled", activation);
            log.debug("Hyperlink activation cancelled uri={}", uri.get());
            return true;
        }
        try {
            Desktop.getDesktop()
                   .browse(uri.get());
            coordinator.recordHyperlinkActivation("ALLOW", "hyperlink.opened", activation);
            log.info("Hyperlink opened uri={}", uri.get());
        } catch (IOException | UnsupportedOperationException exception) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.open.failed", activation);
            log.warn("Hyperlink activation failed uri={}", uri.get(), exception);
            JOptionPane.showMessageDialog(frame, exception.getMessage(), "Hyperlink Error", JOptionPane.ERROR_MESSAGE);
        }
        return true;
    }

    /**
     * Returns whether approve clipboard request is true for the current state.
     */
    private boolean approveClipboardRequest(JFrame frame, TerminalClipboardRequest request) {
        String preview = request.text()
                                .length() > 500 ? request.text()
                                                         .substring(0, 500) + "\n..." : request.text();
        int result = JOptionPane.showConfirmDialog(frame,
                /* language=text */ """
                        Allow remote application to write the local clipboard?
                        
                        Selection: %s
                        Characters: %d
                        Lines: %d
                        
                        %s""".formatted(request.selection()
                                               .isBlank() ? "default" : request.selection(), request.characterCount(), request.lineCount(), preview), "Remote Clipboard Request", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (result != JOptionPane.YES_OPTION) {
            log.info("OSC 52 clipboard request denied selection={} characterCount={}", request.selection(), request.characterCount());
            return false;
        }
        Toolkit.getDefaultToolkit()
               .getSystemClipboard()
               .setContents(new StringSelection(request.text()), null);
        log.info("OSC 52 clipboard request accepted selection={} characterCount={}", request.selection(), request.characterCount());
        return true;
    }

    /**
     * Coordinates the hyperlink uri helper behavior for the surrounding workflow.
     */
    private Optional<URI> hyperlinkUri(String rawUri) {
        if (rawUri == null || rawUri.isBlank()) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(rawUri);
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                return Optional.empty();
            }
            return Optional.of(uri);
        } catch (URISyntaxException exception) {
            log.trace("Hyperlink URI parse failed rawUri={}", rawUri, exception);
            return Optional.empty();
        }
    }

    /**
     * Coordinates the sftp initial directory helper behavior for the surrounding workflow.
     */
    private SftpInitialDirectory sftpInitialDirectory(ServerNode serverNode) {
        DefaultMutableTreeNode serverTreeNode = findNode(serverNode);
        if (serverTreeNode == null) {
            log.debug("SFTP initial directory unavailable because server tree node is missing serverId={}", serverNode.profile.id());
            return SftpInitialDirectory.none();
        }
        Optional<SftpInitialDirectory> selectedDirectory = selectedSession().filter(session -> isSessionUnderServer(session, serverTreeNode))
                                                                            .flatMap(session -> session.coordinator.semanticStateSource()
                                                                                                                   .snapshot()
                                                                                                                   .currentDirectory())
                                                                            .map(SftpInitialDirectory::from);
        if (selectedDirectory.filter(SftpInitialDirectory::trusted)
                             .isPresent()) {
            return selectedDirectory.get();
        }
        Optional<SftpInitialDirectory> firstTrustedDirectory = activeSessions(serverTreeNode).stream()
                                                                                             .map(session -> session.coordinator.semanticStateSource()
                                                                                                                                .snapshot()
                                                                                                                                .currentDirectory())
                                                                                             .flatMap(Optional::stream)
                                                                                             .map(SftpInitialDirectory::from)
                                                                                             .filter(SftpInitialDirectory::trusted)
                                                                                             .findFirst();
        return firstTrustedDirectory.or(() -> selectedDirectory)
                                    .or(() -> activeSessions(serverTreeNode).stream()
                                                                            .map(session -> session.coordinator.semanticStateSource()
                                                                                                               .snapshot()
                                                                                                               .currentDirectory())
                                                                            .flatMap(Optional::stream)
                                                                            .map(SftpInitialDirectory::from)
                                                                            .findFirst())
                                    .orElseGet(SftpInitialDirectory::none);
    }

    private boolean isSessionUnderServer(ActiveSessionNode session, DefaultMutableTreeNode serverTreeNode) {
        DefaultMutableTreeNode sessionTreeNode = findNode(session);
        return sessionTreeNode != null && sessionTreeNode.getParent() == serverTreeNode;
    }

    /**
     * Coordinates the active sessions helper behavior for the surrounding workflow.
     */
    private List<ActiveSessionNode> activeSessions(DefaultMutableTreeNode serverTreeNode) {
        List<ActiveSessionNode> sessions = new ArrayList<>();
        for (int index = 0; index < serverTreeNode.getChildCount(); index++) {
            Object child = ((DefaultMutableTreeNode) serverTreeNode.getChildAt(index)).getUserObject();
            if (child instanceof ActiveSessionNode sessionNode) {
                sessions.add(sessionNode);
            }
        }
        return sessions;
    }

    /**
     * Records the record sftp transfer activity observation for diagnostics and semantic state.
     */
    private void recordSftpTransferActivity(ServerNode serverNode, SftpTransferActivity activity) {
        DefaultMutableTreeNode serverTreeNode = findNode(serverNode);
        if (serverTreeNode == null) {
            log.debug("SFTP transfer activity not recorded because server node is missing serverId={}", serverNode.profile.id());
            return;
        }
        log.debug("Recording SFTP transfer activity serverId={} activity={}", serverNode.profile.id(), activity);
        for (int index = 0; index < serverTreeNode.getChildCount(); index++) {
            Object child = ((DefaultMutableTreeNode) serverTreeNode.getChildAt(index)).getUserObject();
            if (child instanceof ActiveSessionNode sessionNode) {
                sessionNode.coordinator.recordSftpTransferActivity(activity);
            }
        }
    }

    private void recordSelectedSession(String selectedSessionId) {
        for (int index = 0; index < rootTreeNode.getChildCount(); index++) {
            recordSelectedSession((DefaultMutableTreeNode) rootTreeNode.getChildAt(index), selectedSessionId);
        }
    }

    /**
     * Records the record selected session observation for diagnostics and semantic state.
     */
    private void recordSelectedSession(DefaultMutableTreeNode node, String selectedSessionId) {
        Object value = node.getUserObject();
        if (value instanceof ActiveSessionNode sessionNode) {
            sessionNode.coordinator.recordSelected(sessionNode.id.equals(selectedSessionId));
        }
        for (int index = 0; index < node.getChildCount(); index++) {
            recordSelectedSession((DefaultMutableTreeNode) node.getChildAt(index), selectedSessionId);
        }
    }

    /**
     * Converts the current state into the to ssh anti idle policy representation.
     */
    private SshAntiIdlePolicy toSshAntiIdlePolicy(AntiIdleSettings settings) {
        AntiIdleSettings antiIdle = settings == null ? AntiIdleSettings.disabled() : settings;
        return new SshAntiIdlePolicy(antiIdle.enabled(), Duration.ofSeconds(antiIdle.intervalSeconds()), antiIdle.sequence());
    }

    /**
     * Converts the current state into the to ssh keepalive policy representation.
     */
    private SshKeepalivePolicy toSshKeepalivePolicy(SshKeepaliveSettings settings) {
        SshKeepaliveSettings keepalive = settings == null ? SshKeepaliveSettings.disabled() : settings;
        return new SshKeepalivePolicy(keepalive.enabled(), Duration.ofSeconds(keepalive.intervalSeconds()));
    }

    /**
     * Converts the current state into the to ssh port forwarding rules representation.
     */
    private List<cz.auderis.audatty.ssh.SshPortForwardingRule> toSshPortForwardingRules(List<PortForwardingRule> rules) {
        if (rules == null || rules.isEmpty()) {
            return List.of();
        }
        return rules.stream()
                    .map(rule -> new cz.auderis.audatty.ssh.SshPortForwardingRule(rule.name(), toSshPortForwardingKind(rule.kind()), rule.enabled(), rule.bindHost(), rule.bindPort(), rule.targetHost(), rule.targetPort()))
                    .toList();
    }

    /**
     * Converts the current state into the to ssh port forwarding kind representation.
     */
    private SshPortForwardingKind toSshPortForwardingKind(PortForwardingKind kind) {
        return switch (kind) {
            case LOCAL -> SshPortForwardingKind.LOCAL;
            case REMOTE -> SshPortForwardingKind.REMOTE;
            case DYNAMIC -> SshPortForwardingKind.DYNAMIC;
        };
    }

    /**
     * Coordinates the disconnect selected session helper behavior for the surrounding workflow.
     */
    private void disconnectSelectedSession() {
        selectedSession().ifPresent(session -> {
            log.info("Disconnect selected SSH session requested sessionId={} title={}", session.id, session.title);
            session.coordinator.disconnect();
        });
    }

    /**
     * Coordinates the reconnect selected session helper behavior for the surrounding workflow.
     */
    private void reconnectSelectedSession() {
        selectedSession().ifPresent(session -> {
            log.info("Reconnect selected SSH session requested sessionId={} title={}", session.id, session.title);
            session.coordinator.reconnect();
        });
    }

    /**
     * Closes the close selected session flow and updates related state.
     */
    private void closeSelectedSession(JFrame frame) {
        selectedSession().ifPresent(session -> {
            if (!confirmClose(frame, session)) {
                log.debug("Close selected SSH session cancelled sessionId={} title={}", session.id, session.title);
                return;
            }
            log.info("Close selected SSH session accepted sessionId={} title={}", session.id, session.title);
            mcpSessionRegistry.remove(session.id);
            selectedTreeNode().ifPresent(treeModel::removeNodeFromParent);
            refreshActionState();
        });
    }

    /**
     * Returns whether confirm close is true for the current state.
     */
    private boolean confirmClose(JFrame frame, ActiveSessionNode session) {
        if (session.coordinator.canDisconnect()) {
            int result = JOptionPane.showConfirmDialog(frame, "Close active session " + session.title + "?", "Close Session", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (result != JOptionPane.YES_OPTION) {
                log.debug("Close active SSH session prompt declined sessionId={} title={}", session.id, session.title);
                return false;
            }
            log.info("Close active SSH session confirmed sessionId={} title={}", session.id, session.title);
            session.coordinator.disconnect();
        }
        return true;
    }

    /**
     * Returns whether has active session descendant is true for the current state.
     */
    private boolean hasActiveSessionDescendant(DefaultMutableTreeNode node) {
        for (int i = 0; i < node.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) node.getChildAt(i);
            if (child.getUserObject() instanceof ActiveSessionNode || hasActiveSessionDescendant(child)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Closes the close active session descendants flow and updates related state.
     */
    private void closeActiveSessionDescendants(DefaultMutableTreeNode node) {
        for (int i = 0; i < node.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) node.getChildAt(i);
            if (child.getUserObject() instanceof ActiveSessionNode session) {
                log.info("Closing active descendant SSH session sessionId={} title={}", session.id, session.title);
                mcpSessionRegistry.remove(session.id);
                if (session.coordinator.canDisconnect()) {
                    session.coordinator.disconnect();
                }
            }
            closeActiveSessionDescendants(child);
        }
    }

    /**
     * Shows the show preferences dialog UI or diagnostic view.
     */
    private void showPreferencesDialog(JFrame frame) {
        log.info("Application preferences requested");
        try {
            ApplicationSettings current = settingsStore.load();
            new PreferencesDialog(configurationPanelAssembler).show(frame, current)
                                                              .ifPresent(updatedSettings -> {
                                                                  try {
                                                                      settings = new ApplicationSettings(updatedSettings.applicationName(), updatedSettings.lastHost(), updatedSettings.lastPort(), updatedSettings.lastUsername(), updatedSettings.lastPrivateKeyFile(), updatedSettings.scrollbackSize(), updatedSettings.terminalPreferences(), updatedSettings.configurationTree()
                                                                                                                                                                                                                                                                                                                                                                  .withInternalRoot(toConnectionGroup((GroupNode) internalRootTreeNode.getUserObject(), internalRootTreeNode))
                                                                                                                                                                                                                                                                                                                                                                  .withVirtualServerOverlays(virtualServerOverlays()), updatedSettings.mcpSettings(), updatedSettings.inputSequences(), updatedSettings.presentationSettings(), updatedSettings.sensitiveTextEntries());
                                                                      settingsStore.save(settings);
                                                                      log.info("Application preferences saved mcpEnabled={} showSpecialKeys={}", settings.mcpSettings()
                                                                                                                                                         .enabled(), settings.presentationSettings()
                                                                                                                                                                             .showSpecialKeys());
                                                                  } catch (IOException exception) {
                                                                      log.warn("Unable to save application preferences", exception);
                                                                      JOptionPane.showMessageDialog(frame, exception.getMessage(), "Settings Error", JOptionPane.ERROR_MESSAGE);
                                                                  }
                                                              });
        } catch (IOException exception) {
            log.warn("Unable to load application preferences", exception);
            JOptionPane.showMessageDialog(frame, exception.getMessage(), "Settings Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Shows the show mcp status UI or diagnostic view.
     */
    private void showMcpStatus(JFrame frame) {
        McpRuntimeStatus status = mcpRuntime.status();
        log.info("MCP status requested state={} bindAddress={} port={}", status.state(), status.bindAddress(), status.port());
        String endpoint = status.bindAddress()
                                .isBlank() ? "not available" : "http://" + status.bindAddress() + ":" + status.port() + "/mcp";
        JOptionPane.showMessageDialog(frame,
                /* language=text */ """
                        State: %s
                        Endpoint: %s%s""".formatted(status.state(), endpoint, status.message()
                                                                                    .isBlank() ? "" : "\nMessage: " + status.message()), "MCP Status", JOptionPane.INFORMATION_MESSAGE);
        if (mcpStatusLabel != null) {
            mcpStatusLabel.setText(mcpStatusText());
        }
    }

    private void showDiagnostics(JFrame frame) {
        log.info("Diagnostics requested");
        DiagnosticsDialog.showDialog(frame, AudattyLogging.internalLogBuffer());
    }

    /**
     * Resets the reset mcp access state to its baseline behavior.
     */
    private void resetMcpAccess(JFrame frame) {
        log.info("Reset AI access requested from Help menu");
        mcpAccessControl.resetApprovals();
        mcpSessionRegistry.resetControlGrants();
        JOptionPane.showMessageDialog(frame, "AI access approval has been reset. MCP clients must request access again.", "Reset AI Access", JOptionPane.INFORMATION_MESSAGE);
    }

    /**
     * Shows the show session diagnostics UI or diagnostic view.
     */
    private void showSessionDiagnostics(JFrame frame) {
        log.info("Session diagnostics requested");
        selectedSession().ifPresent(session -> {
            JTextArea textArea = new JTextArea(new SessionSemanticDiagnosticsFormatter().format(session.coordinator.semanticStateSource()
                                                                                                                   .snapshot()), 18, 72);
            textArea.setEditable(false);
            textArea.setCaretPosition(0);
            textArea.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            JOptionPane.showMessageDialog(frame, new JScrollPane(textArea), "Session Diagnostics", JOptionPane.INFORMATION_MESSAGE);
        });
    }

    /**
     * Coordinates the send sensitive text helper behavior for the surrounding workflow.
     */
    private void sendSensitiveText(JFrame frame) {
        selectedSession().ifPresent(session -> SensitiveTextDialog.promptStoredSensitiveText(frame, "Send Sensitive Text", "Send sensitive text to " + session.title + ". The value is not logged.", settings.sensitiveTextEntries(), entries -> saveSensitiveTextEntries(frame, entries))
                                                                  .ifPresent(text -> {
                                                                      try {
                                                                          log.info("Sending sensitive text to session sessionId={} title={} characterCount={}", session.id, session.title, text.length);
                                                                          session.coordinator.sendSensitiveText(text);
                                                                      } finally {
                                                                          Arrays.fill(text, '\0');
                                                                      }
                                                                  }));
    }

    /**
     * Persists the save sensitive text entries state from the current view.
     */
    private void saveSensitiveTextEntries(JFrame frame, List<SensitiveTextEntry> entries) {
        try {
            settings = settings.withSensitiveTextEntries(entries);
            settingsStore.save(settings);
            log.info("Sensitive text entries saved entryCount={}", entries.size());
        } catch (IOException exception) {
            log.warn("Unable to save sensitive text entries", exception);
            JOptionPane.showMessageDialog(frame, exception.getMessage(), "Settings Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Coordinates the refresh action state helper behavior for the surrounding workflow.
     */
    private void refreshActionState() {
        if (connectAction == null) {
            return;
        }
        Optional<ActiveSessionNode> selectedSession = selectedSession();
        boolean hasSelectedSession = selectedSession.isPresent();
        disconnectAction.setEnabled(selectedSession.map(session -> session.coordinator.canDisconnect())
                                                   .orElse(false));
        reconnectAction.setEnabled(selectedSession.map(session -> session.coordinator.canReconnect())
                                                  .orElse(false));
        closeSessionAction.setEnabled(hasSelectedSession);
        copyAction.setEnabled(hasSelectedSession);
        pasteAction.setEnabled(hasSelectedSession);
        commandEditorAction.setEnabled(hasSelectedSession);
        inputSequencesAction.setEnabled(hasSelectedSession);
        sensitiveInputAction.setEnabled(selectedSession.map(session -> session.coordinator.canDisconnect())
                                                       .orElse(false));
        sessionDiagnosticsAction.setEnabled(hasSelectedSession);
        specialKeyModeAction.setEnabled(hasSelectedSession);
        presentationModeAction.setEnabled(hasSelectedSession || PresentationWindow.isPresenting());
        specialKeyModeAction.putValue(Action.SELECTED_KEY, selectedSession.map(session -> session.terminalPanel.specialKeysSentToServer())
                                                                          .orElse(false));
        presentationModeAction.putValue(Action.SELECTED_KEY, PresentationWindow.isPresenting());
        if (presentingSession != null) {
            updatePresentationPalette(presentingSession.terminalPanel.presentationKeystrokeMode());
        } else if (presentationPalette != null) {
            presentationPalette.setVisible(false);
        }
        addGroupAction.setEnabled(selectedGroupTreeNode().isPresent());
        addServerAction.setEnabled(selectedGroupTreeNode().isPresent());
        duplicateNodeAction.setEnabled(selectedTreeNode().filter(node -> !isProtectedRootNode(node))
                                                         .filter(node -> !(node.getUserObject() instanceof ActiveSessionNode))
                                                         .filter(node -> !(node.getUserObject() instanceof GroupNode groupNode) || groupNode.persisted)
                                                         .filter(node -> !(node.getUserObject() instanceof ServerNode serverNode) || serverNode.persisted)
                                                         .isPresent());
        moveUpAction.setEnabled(canMoveSelectedNode(-1));
        moveDownAction.setEnabled(canMoveSelectedNode(1));
        deleteNodeAction.setEnabled(selectedTreeNode().filter(node -> !isProtectedRootNode(node))
                                                      .filter(node -> !(node.getUserObject() instanceof GroupNode groupNode) || groupNode.persisted)
                                                      .filter(node -> !(node.getUserObject() instanceof ServerNode serverNode) || serverNode.persisted)
                                                      .isPresent());
    }

    /**
     * Returns whether can move selected node is true for the current state.
     */
    private boolean canMoveSelectedNode(int direction) {
        return selectedTreeNode().filter(node -> !isProtectedRootNode(node))
                                 .filter(node -> !(node.getUserObject() instanceof ActiveSessionNode))
                                 .filter(node -> !(node.getUserObject() instanceof GroupNode groupNode) || groupNode.persisted)
                                 .filter(node -> !(node.getUserObject() instanceof ServerNode serverNode) || serverNode.persisted)
                                 .map(node -> {
                                     DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
                                     if (parent == null) {
                                         return false;
                                     }
                                     int targetIndex = parent.getIndex(node) + direction;
                                     return targetIndex >= 0 && targetIndex < parent.getChildCount();
                                 })
                                 .orElse(false);
    }

    /**
     * Updates the update status state from the latest inputs.
     */
    private void updateStatus(ActiveSessionNode session) {
        String keyMode = session.terminalPanel.specialKeysSentToServer() ? "SPECIAL KEYS: SERVER" : "SPECIAL KEYS: APP";
        String semanticStatus = session.coordinator.semanticStateSource()
                                                   .snapshot()
                                                   .discrepancies()
                                                   .isEmpty() ? "" : " | SEMANTIC: CHECK";
        statusLabel.setText(session.status.displayText() + " | " + keyMode + semanticStatus);
    }

    private Optional<Object> selectedUserObject() {
        return selectedTreeNode().map(DefaultMutableTreeNode::getUserObject);
    }

    /**
     * Coordinates the selected tree node helper behavior for the surrounding workflow.
     */
    private Optional<DefaultMutableTreeNode> selectedTreeNode() {
        TreePath path = connectionTree == null ? null : connectionTree.getSelectionPath();
        if (path == null) {
            return Optional.empty();
        }
        return Optional.of((DefaultMutableTreeNode) path.getLastPathComponent());
    }

    private boolean isProtectedRootNode(DefaultMutableTreeNode node) {
        return node == rootTreeNode || node == internalRootTreeNode;
    }

    /**
     * Coordinates the selected group tree node helper behavior for the surrounding workflow.
     */
    private Optional<DefaultMutableTreeNode> selectedGroupTreeNode() {
        return selectedTreeNode().flatMap(node -> {
            Object userObject = node.getUserObject();
            if (userObject instanceof GroupNode groupNode && groupNode.persisted) {
                return Optional.of(node);
            }
            if (userObject instanceof ServerNode || userObject instanceof ActiveSessionNode) {
                DefaultMutableTreeNode parent = (DefaultMutableTreeNode) node.getParent();
                while (parent != null && (!(parent.getUserObject() instanceof GroupNode groupNode) || !groupNode.persisted)) {
                    parent = (DefaultMutableTreeNode) parent.getParent();
                }
                return Optional.ofNullable(parent);
            }
            return Optional.empty();
        });
    }

    private Optional<ActiveSessionNode> selectedSession() {
        return selectedUserObject().filter(ActiveSessionNode.class::isInstance)
                                   .map(ActiveSessionNode.class::cast);
    }

    private DefaultMutableTreeNode findNode(Object userObject) {
        return findNode(rootTreeNode, userObject);
    }

    /**
     * Finds the find node entry in the current model.
     */
    private DefaultMutableTreeNode findNode(DefaultMutableTreeNode node, Object userObject) {
        if (node.getUserObject() == userObject) {
            return node;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            DefaultMutableTreeNode found = findNode((DefaultMutableTreeNode) node.getChildAt(i), userObject);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private Optional<ServerNode> findServerById(String profileId) {
        return findServerById(rootTreeNode, profileId == null ? "" : profileId.trim());
    }

    /**
     * Finds the find server by id entry in the current model.
     */
    private Optional<ServerNode> findServerById(DefaultMutableTreeNode node, String profileId) {
        Object userObject = node.getUserObject();
        if (userObject instanceof ServerNode serverNode && serverNode.profile.id()
                                                                             .equals(profileId)) {
            return Optional.of(serverNode);
        }
        for (int index = 0; index < node.getChildCount(); index++) {
            Optional<ServerNode> found = findServerById((DefaultMutableTreeNode) node.getChildAt(index), profileId);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    private Optional<ActiveSessionNode> findSessionById(String sessionId) {
        return findSessionById(rootTreeNode, sessionId == null ? "" : sessionId.trim());
    }

    /**
     * Finds the find session by id entry in the current model.
     */
    private Optional<ActiveSessionNode> findSessionById(DefaultMutableTreeNode node, String sessionId) {
        Object userObject = node.getUserObject();
        if (userObject instanceof ActiveSessionNode sessionNode && sessionNode.id.equals(sessionId)) {
            return Optional.of(sessionNode);
        }
        for (int index = 0; index < node.getChildCount(); index++) {
            Optional<ActiveSessionNode> found = findSessionById((DefaultMutableTreeNode) node.getChildAt(index), sessionId);
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }

    /**
     * Coordinates the effective settings helper behavior for the surrounding workflow.
     */
    private EffectiveConnectionSettings effectiveSettings(ServerNode serverNode) {
        DefaultMutableTreeNode serverTreeNode = findNode(serverNode);
        List<ConnectionGroup> groups = new ArrayList<>();
        TreePath path = new TreePath(serverTreeNode.getPath());
        for (Object component : path.getPath()) {
            DefaultMutableTreeNode treeNode = (DefaultMutableTreeNode) component;
            if (treeNode.getUserObject() instanceof GroupNode groupNode) {
                groups.add(toConnectionGroup(groupNode, treeNode));
            }
        }
        return EffectiveConnectionSettings.resolve(settings, groups, serverNode.profile);
    }

    private TerminalPreferences ancestorTerminalPreferences(ServerNode serverNode) {
        return ancestorEffectiveSettings(serverNode).terminalPreferences();
    }

    /**
     * Coordinates the ancestor terminal preferences helper behavior for the surrounding workflow.
     */
    private TerminalPreferences ancestorTerminalPreferences(GroupNode groupNode) {
        TerminalPreferences resolved = settings.terminalPreferences();
        DefaultMutableTreeNode groupTreeNode = findNode(groupNode);
        if (groupTreeNode == null) {
            return resolved;
        }
        TreePath path = new TreePath(groupTreeNode.getPath());
        for (Object component : path.getPath()) {
            DefaultMutableTreeNode treeNode = (DefaultMutableTreeNode) component;
            if (treeNode == groupTreeNode) {
                break;
            }
            if (treeNode.getUserObject() instanceof GroupNode ancestor) {
                resolved = ancestor.terminalPreferences.applyTo(resolved);
            }
        }
        return resolved;
    }

    /**
     * Coordinates the ancestor effective settings helper behavior for the surrounding workflow.
     */
    private EffectiveConnectionSettings ancestorEffectiveSettings(ServerNode serverNode) {
        SavedServerProfile profile = serverNode.profile;
        SavedServerProfile withoutLocalInheritedSettings = new SavedServerProfile(profile.id(), profile.name(), profile.host(), profile.port(), profile.username(), null, "", profile.startupCommand(), profile.presentationTitle(), InheritableTerminalPreferences.empty(), profile.mcpAccessPreset(), profile.antiIdleSettings(), profile.keepaliveSettings(), profile.portForwardingRules());
        return EffectiveConnectionSettings.resolve(settings, ancestorGroups(serverNode), withoutLocalInheritedSettings);
    }

    /**
     * Coordinates the ancestor groups helper behavior for the surrounding workflow.
     */
    private List<ConnectionGroup> ancestorGroups(ServerNode serverNode) {
        DefaultMutableTreeNode serverTreeNode = findNode(serverNode);
        List<ConnectionGroup> groups = new ArrayList<>();
        TreePath path = new TreePath(serverTreeNode.getPath());
        for (Object component : path.getPath()) {
            DefaultMutableTreeNode treeNode = (DefaultMutableTreeNode) component;
            if (treeNode.getUserObject() instanceof GroupNode groupNode) {
                groups.add(toConnectionGroup(groupNode, treeNode));
            }
        }
        return groups;
    }

    private SavedServerAuthentication selectedAuthentication(JComboBox<SavedServerAuthentication> authenticationBox, EffectiveConnectionSettings effective) {
        SavedServerAuthentication selected = selectedNullable(authenticationBox);
        return selected == null ? effective.authentication() : selected;
    }

    /**
     * Converts the current state into the to tree representation.
     */
    private DefaultMutableTreeNode toTree(ConnectionGroup group) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(new GroupNode(group.id(), group.name(), group.terminalPreferences(), group.authenticationSettings(), group.sourceType(), true));
        for (ConnectionGroup childGroup : group.groups()) {
            node.add(toTree(childGroup));
        }
        for (SavedServerProfile server : group.servers()) {
            node.add(new DefaultMutableTreeNode(new ServerNode(server)));
        }
        return node;
    }

    private void addSshConfigVirtualGroup(DefaultMutableTreeNode parent) {
        boolean enabled = settings.configurationTree()
                                  .sources()
                                  .stream()
                                  .anyMatch(source -> source.type() == ConfigurationSourceType.SSH_CONFIG && source.enabled());
        if (!enabled) {
            return;
        }
        try {
            List<SshConfigHost> hosts = SshConfigVirtualSource.userDefault()
                                                              .load();
            if (hosts.isEmpty()) {
                return;
            }
            GroupNode group = new GroupNode("ssh-config", "OpenSSH config", InheritableTerminalPreferences.empty(), InheritableAuthenticationSettings.empty(), ConfigurationSourceType.SSH_CONFIG, false);
            DefaultMutableTreeNode groupNode = new DefaultMutableTreeNode(group);
            for (SshConfigHost host : hosts) {
                VirtualServerOverlay overlay = settings.configurationTree()
                                                       .overlay("ssh-config", host.pattern())
                                                       .orElseGet(() -> VirtualServerOverlay.empty("ssh-config", host.pattern()));
                groupNode.add(new DefaultMutableTreeNode(new ServerNode(host.toProfile(overlay), false, "ssh-config")));
            }
            parent.add(groupNode);
            log.info("OpenSSH config virtual group loaded hostCount={}", hosts.size());
        } catch (IOException exception) {
            log.warn("Unable to load OpenSSH config virtual group", exception);
        }
    }

    /**
     * Converts the current state into the to connection group representation.
     */
    private ConnectionGroup toConnectionGroup(GroupNode groupNode, DefaultMutableTreeNode treeNode) {
        List<ConnectionGroup> groups = new ArrayList<>();
        List<SavedServerProfile> servers = new ArrayList<>();
        for (int i = 0; i < treeNode.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) treeNode.getChildAt(i);
            Object userObject = child.getUserObject();
            if (userObject instanceof GroupNode childGroup && childGroup.persisted) {
                groups.add(toConnectionGroup(childGroup, child));
            } else if (userObject instanceof ServerNode serverNode && serverNode.persisted) {
                servers.add(serverNode.profile);
            }
        }
        return new ConnectionGroup(groupNode.id, groupNode.name, groupNode.terminalPreferences, groupNode.authenticationSettings, groups, servers, groupNode.sourceType);
    }

    private List<VirtualServerOverlay> virtualServerOverlays() {
        List<VirtualServerOverlay> overlays = new ArrayList<>();
        collectVirtualServerOverlays(rootTreeNode, overlays);
        return overlays;
    }

    private void collectVirtualServerOverlays(DefaultMutableTreeNode treeNode, List<VirtualServerOverlay> overlays) {
        Object userObject = treeNode.getUserObject();
        if (userObject instanceof ServerNode serverNode && !serverNode.persisted) {
            SavedServerProfile profile = serverNode.profile;
            overlays.add(new VirtualServerOverlay(serverNode.sourceId, profile.name(), profile.presentationTitle(), profile.terminalPreferences(), profile.mcpAccessEnabled(), profile.mcpAccessPreset(), profile.antiIdleSettings(), profile.keepaliveSettings(), profile.portForwardingRules()));
        }
        for (int i = 0; i < treeNode.getChildCount(); i++) {
            collectVirtualServerOverlays((DefaultMutableTreeNode) treeNode.getChildAt(i), overlays);
        }
    }

    /**
     * Persists the save settings state from the current view.
     */
    private void saveSettings(JFrame frame) {
        try {
            settings = new ApplicationSettings(settings.applicationName(), settings.lastHost(), settings.lastPort(), settings.lastUsername(), settings.lastPrivateKeyFile(), settings.scrollbackSize(), settings.terminalPreferences(), settings.configurationTree()
                                                                                                                                                                                                                                                .withInternalRoot(toConnectionGroup((GroupNode) internalRootTreeNode.getUserObject(), internalRootTreeNode))
                                                                                                                                                                                                                                                .withVirtualServerOverlays(virtualServerOverlays()), settings.mcpSettings(), settings.inputSequences(), settings.presentationSettings(), settings.sensitiveTextEntries());
            settingsStore.save(settings);
            log.info("Connection profile settings saved groupCount={} serverCount={}", settings.rootGroup()
                                                                                               .groups()
                                                                                               .size(), settings.rootGroup()
                                                                                                                .servers()
                                                                                                                .size());
        } catch (IOException exception) {
            log.warn("Unable to save connection profile settings", exception);
            JOptionPane.showMessageDialog(frame, exception.getMessage(), "Settings Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /**
     * Loads the load settings state into the current view.
     */
    private ApplicationSettings loadSettings(JFrame frame) {
        try {
            ApplicationSettings loadedSettings = settingsStore.load();
            log.info("Application settings loaded into main window");
            return loadedSettings;
        } catch (IOException exception) {
            log.warn("Unable to load application settings; using defaults", exception);
            JOptionPane.showMessageDialog(frame, exception.getMessage(), "Settings Error", JOptionPane.ERROR_MESSAGE);
            return ApplicationSettings.defaults();
        }
    }

    private void expandAllRows() {
        for (int row = 0; row < connectionTree.getRowCount(); row++) {
            connectionTree.expandRow(row);
        }
    }

    /**
     * Converts the current state into the to terminal panel preferences representation.
     */
    private TerminalPanelPreferences toTerminalPanelPreferences(TerminalPreferences preferences) {
        TerminalTheme theme = preferences.theme() == TerminalThemeName.LIGHT ? TerminalTheme.light() : TerminalTheme.dark();
        return new TerminalPanelPreferences(preferences.fontFamily(), preferences.fontSize(), theme, toTerminalCursorStyle(preferences.cursorStyle()), toTerminalFontRendering(preferences.fontRenderingMode()), toTerminalPastePolicy(preferences.pastePolicy()), parseColor(preferences.borderColor()).orElse(null), preferences.borderSize() == null ? 0 : preferences.borderSize(), parseColor(preferences.tintColor()).orElse(null), preferences.tintStrength() == null ? 0 : preferences.tintStrength());
    }

    /**
     * Converts the current state into the to terminal cursor style representation.
     */
    private TerminalCursorStyle toTerminalCursorStyle(CursorStyle cursorStyle) {
        return switch (cursorStyle) {
            case BLOCK -> TerminalCursorStyle.BLOCK;
            case UNDERLINE -> TerminalCursorStyle.UNDERLINE;
            case BAR -> TerminalCursorStyle.BAR;
        };
    }

    /**
     * Converts the current state into the to terminal font rendering representation.
     */
    private TerminalFontRendering toTerminalFontRendering(FontRenderingMode fontRenderingMode) {
        return switch (fontRenderingMode) {
            case NORMAL -> TerminalFontRendering.NORMAL;
            case ANTIALIAS -> TerminalFontRendering.ANTIALIAS;
            case CLEAR_TYPE -> TerminalFontRendering.CLEAR_TYPE;
        };
    }

    /**
     * Converts the current state into the to terminal paste policy representation.
     */
    private TerminalPastePolicy toTerminalPastePolicy(PastePolicy pastePolicy) {
        return switch (pastePolicy) {
            case CONFIRM_MULTILINE -> TerminalPastePolicy.CONFIRM_MULTILINE;
            case PASTE_IMMEDIATELY -> TerminalPastePolicy.PASTE_IMMEDIATELY;
            case REJECT_MULTILINE -> TerminalPastePolicy.REJECT_MULTILINE;
        };
    }

    private int lineCount(String text) {
        return text == null || text.isEmpty() ? 0 : (int) text.chars()
                                                              .filter(character -> character == '\n')
                                                              .count() + 1;
    }

    /**
     * Coordinates the private key file helper behavior for the surrounding workflow.
     */
    private String privateKeyFile(SshConnectionParameters parameters) {
        return switch (parameters.authentication()) {
            case SshAuthentication.Password ignored -> "";
            case SshAuthentication.PublicKeyFile publicKey -> publicKey.privateKeyFile()
                                                                       .toString();
        };
    }

    /**
     * Coordinates the authentication helper behavior for the surrounding workflow.
     */
    private SavedServerAuthentication authentication(SshConnectionParameters parameters) {
        return switch (parameters.authentication()) {
            case SshAuthentication.Password ignored -> SavedServerAuthentication.PASSWORD;
            case SshAuthentication.PublicKeyFile ignored -> SavedServerAuthentication.PUBLIC_KEY;
        };
    }

    private Integer optionalInteger(String text) {
        String value = text == null ? "" : text.trim();
        return value.isEmpty() ? null : Integer.parseInt(value);
    }

    /**
     * Coordinates the optional integer or null helper behavior for the surrounding workflow.
     */
    private Integer optionalIntegerOrNull(String text) {
        try {
            return optionalInteger(text);
        } catch (NumberFormatException exception) {
            log.trace("Ignoring non-numeric optional integer while updating live preview value={}", text, exception);
            return null;
        }
    }

    private String blankToNull(String text) {
        String value = text == null ? "" : text.trim();
        return value.isEmpty() ? null : value;
    }

    private String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    /**
     * Parses the parse color value from user or protocol input.
     */
    private Optional<Color> parseColor(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(Color.decode(text));
    }

    private String toHex(Color color) {
        return String.format("#%02X%02X%02X", color.getRed(), color.getGreen(), color.getBlue());
    }

    private String colorLabel(String color) {
        return color == null ? "none" : color;
    }

    private String valueLabel(Integer value) {
        return value == null ? "none" : value.toString();
    }

    /**
     * Enumerates node icon kind values used by desktop application behavior.
     */
    private enum NodeIconKind {
        APPLICATION, GROUP, SERVER, SESSION_ACTIVE, SESSION_DISCONNECTED, SESSION_RECONNECT_FAILED
    }

    /**
     * Enumerates palette icon kind values used by desktop application behavior.
     */
    private enum PaletteIconKind {
        NONE, SPECIAL, FOLLOWING
    }

    @FunctionalInterface
    private interface SimpleDocumentListener extends DocumentListener {
        @Override
        default void insertUpdate(DocumentEvent event) {
            update();
        }

        void update();

        @Override
        default void removeUpdate(DocumentEvent event) {
            update();
        }

        @Override
        default void changedUpdate(DocumentEvent event) {
            update();
        }
    }

    /**
     * Provides application root node behavior for desktop application code.
     */
    private record ApplicationNode(String name) {
        private ApplicationNode(String name) {
            this.name = name == null || name.isBlank() ? "Audatty" : name;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public String toString() {
            return name;
        }
    }

    /**
     * Provides group node behavior for desktop application code.
     */
    private static final class GroupNode {
        private final String id;
        private final ConfigurationSourceType sourceType;
        private final boolean persisted;
        private String name;
        private InheritableTerminalPreferences terminalPreferences;
        private InheritableAuthenticationSettings authenticationSettings;

        private GroupNode(String id, String name, InheritableTerminalPreferences terminalPreferences, InheritableAuthenticationSettings authenticationSettings) {
            this(id, name, terminalPreferences, authenticationSettings, ConfigurationSourceType.INTERNAL, true);
        }

        private GroupNode(String id, String name, InheritableTerminalPreferences terminalPreferences, InheritableAuthenticationSettings authenticationSettings, ConfigurationSourceType sourceType, boolean persisted) {
            this.id = id;
            this.name = name;
            this.terminalPreferences = terminalPreferences;
            this.authenticationSettings = authenticationSettings;
            this.sourceType = sourceType == null ? ConfigurationSourceType.INTERNAL : sourceType;
            this.persisted = persisted;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public String toString() {
            return name;
        }
    }

    /**
     * Provides server node behavior for the surrounding package.
     */
    private static final class ServerNode {
        private final boolean persisted;
        private final String sourceId;
        private SavedServerProfile profile;

        private ServerNode(SavedServerProfile profile) {
            this(profile, true);
        }

        private ServerNode(SavedServerProfile profile, boolean persisted) {
            this(profile, persisted, "internal");
        }

        private ServerNode(SavedServerProfile profile, boolean persisted, String sourceId) {
            this.profile = profile;
            this.persisted = persisted;
            this.sourceId = sourceId == null ? "" : sourceId;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public String toString() {
            return profile.name();
        }
    }

    /**
     * Provides active session node behavior for desktop application code.
     */
    private static final class ActiveSessionNode {
        private final String id;
        private final String title;
        private final String presentationTitle;
        private final TerminalPanel terminalPanel;
        private final TerminalSessionCoordinator coordinator;
        private TerminalSessionStatus status = TerminalSessionStatus.disconnected(false);

        private ActiveSessionNode(String id, String title, String presentationTitle, TerminalPanel terminalPanel, TerminalSessionCoordinator coordinator) {
            this.id = id;
            this.title = title;
            this.presentationTitle = presentationTitle == null ? "" : presentationTitle;
            this.terminalPanel = terminalPanel;
            this.coordinator = coordinator;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public String toString() {
            return title + " [" + status.connectionState() + "]";
        }
    }

    /**
     * Provides connection tree cell renderer behavior for the surrounding package.
     */
    private static final class ConnectionTreeCellRenderer extends DefaultTreeCellRenderer {
        private static final long serialVersionUID = 1L;

        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded, boolean leaf, int row, boolean hasFocus) {
            Component component = super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);
            Object userObject = ((DefaultMutableTreeNode) value).getUserObject();
            if (userObject instanceof ApplicationNode) {
                setIcon(new NodeIcon(new Color(89, 101, 120), NodeIconKind.APPLICATION));
            } else if (userObject instanceof GroupNode) {
                setIcon(new NodeIcon(new Color(212, 154, 42), NodeIconKind.GROUP));
            } else if (userObject instanceof ServerNode) {
                setIcon(new NodeIcon(new Color(74, 128, 191), NodeIconKind.SERVER));
            } else if (userObject instanceof ActiveSessionNode session) {
                setIcon(sessionIcon(session));
            }
            return component;
        }

        private Icon sessionIcon(ActiveSessionNode session) {
            if (session.status.connectionState() == SshConnectionState.FAILED && session.coordinator.canReconnect()) {
                return new NodeIcon(new Color(197, 76, 70), NodeIconKind.SESSION_RECONNECT_FAILED);
            }
            if (session.status.connectionState() == SshConnectionState.DISCONNECTED) {
                return new NodeIcon(new Color(132, 141, 151), NodeIconKind.SESSION_DISCONNECTED);
            }
            return new NodeIcon(new Color(68, 157, 99), NodeIconKind.SESSION_ACTIVE);
        }
    }

    /**
     * Provides node icon behavior for desktop application code.
     */
    private record NodeIcon(Color color, NodeIconKind kind) implements Icon {

        /**
         * {@inheritDoc}
         */
        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            graphics.setColor(color);
            switch (kind) {
                case APPLICATION -> {
                    graphics.fillRoundRect(x + 2, y + 2, 12, 12, 3, 3);
                    graphics.setColor(Color.WHITE);
                    graphics.fillRect(x + 5, y + 5, 6, 1);
                    graphics.fillRect(x + 5, y + 8, 6, 1);
                    graphics.fillRect(x + 5, y + 11, 6, 1);
                }
                case GROUP -> {
                    graphics.fillRoundRect(x + 1, y + 5, 14, 10, 3, 3);
                    graphics.fillRoundRect(x + 3, y + 2, 7, 5, 2, 2);
                }
                case SERVER -> {
                    graphics.fillRoundRect(x + 3, y + 1, 10, 14, 3, 3);
                    graphics.setColor(Color.WHITE);
                    graphics.fillRect(x + 5, y + 4, 6, 1);
                    graphics.fillRect(x + 5, y + 8, 6, 1);
                    graphics.fillRect(x + 5, y + 12, 6, 1);
                }
                case SESSION_ACTIVE -> {
                    graphics.fillOval(x + 2, y + 2, 12, 12);
                    graphics.setColor(Color.WHITE);
                    graphics.fillOval(x + 6, y + 6, 4, 4);
                }
                case SESSION_DISCONNECTED -> {
                    graphics.drawOval(x + 2, y + 2, 12, 12);
                    graphics.drawLine(x + 5, y + 8, x + 11, y + 8);
                }
                case SESSION_RECONNECT_FAILED -> {
                    graphics.fillOval(x + 2, y + 2, 12, 12);
                    graphics.setColor(Color.WHITE);
                    graphics.drawLine(x + 5, y + 5, x + 11, y + 11);
                    graphics.drawLine(x + 11, y + 5, x + 5, y + 11);
                }
            }
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public int getIconWidth() {
            return 16;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public int getIconHeight() {
            return 16;
        }
    }

    /**
     * Provides inherit icon behavior for the surrounding package.
     */
    private static final class InheritIcon implements Icon {

        /**
         * {@inheritDoc}
         */
        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            graphics.setColor(new Color(75, 85, 99));
            graphics.drawArc(x + 3, y + 3, 10, 10, 45, 270);
            graphics.drawLine(x + 4, y + 8, x + 2, y + 12);
            graphics.drawLine(x + 4, y + 8, x + 8, y + 10);
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public int getIconWidth() {
            return 16;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public int getIconHeight() {
            return 16;
        }
    }

    /**
     * Provides palette icon behavior for desktop application code.
     */
    private record PaletteIcon(PaletteIconKind kind) implements Icon {

        private static final int SIZE = 18;

        /**
         * {@inheritDoc}
         */
        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
            Graphics2D graphics2d = (Graphics2D) graphics.create();
            try {
                graphics2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                graphics2d.setColor(component.isEnabled() ? new Color(40, 40, 40) : new Color(140, 140, 140));
                graphics2d.drawRoundRect(x + 2, y + 3, 14, 11, 3, 3);
                graphics2d.setFont(component.getFont()
                                            .deriveFont(Font.BOLD, 9f));
                switch (kind) {
                    case NONE -> {
                        graphics2d.drawLine(x + 3, y + 15, x + 16, y + 2);
                    }
                    case SPECIAL -> {
                        graphics2d.drawString("*", x + 7, y + 12);
                    }
                    case FOLLOWING -> {
                        graphics2d.drawString("*", x + 4, y + 12);
                        graphics2d.drawString("+", x + 10, y + 12);
                    }
                }
            } finally {
                graphics2d.dispose();
            }
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public int getIconWidth() {
            return SIZE;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public int getIconHeight() {
            return SIZE;
        }
    }

    private final class MainWindowConfigurationTabModel implements ConfigurationTabModel {
        private final JFrame frame;
        private final GroupNode groupNode;
        private final ServerNode serverNode;

        private MainWindowConfigurationTabModel(JFrame frame, GroupNode groupNode, ServerNode serverNode) {
            this.frame = frame;
            this.groupNode = groupNode;
            this.serverNode = serverNode;
        }

        @Override
        public JComponent createTabContent(String tabId, ConfigurationEditorContext context) {
            return switch (tabId) {
                case "group.main" -> groupMainPanel(frame, groupNode);
                case "group.authentication" -> groupAuthenticationPanel(frame, groupNode);
                case "group.visual" -> groupVisualPanel(frame, groupNode);
                case "group.shell" -> groupShellIntegrationPanel(frame, groupNode);
                case "virtual-group.overview" -> virtualGroupOverviewPanel(groupNode);
                case "server.main" -> serverMainPanel(frame, serverNode);
                case "server.connection" -> serverConnectionPanel(frame, serverNode);
                case "server.authentication" -> serverAuthenticationPanel(frame, serverNode);
                case "server.network" -> serverNetworkPanel(frame, serverNode);
                case "server.shell" -> serverShellIntegrationPanel(frame, serverNode);
                case "server.presentation", "virtual-server.presentation" -> serverPresentationPanel(frame, serverNode);
                case "server.visual", "virtual-server.visual" -> terminalVisualPanel(frame, serverNode);
                case "virtual-server.main" -> virtualServerMainPanel(frame, serverNode);
                default -> throw new IllegalArgumentException("Unsupported configuration tab id: " + tabId);
            };
        }

        private JPanel virtualGroupOverviewPanel(GroupNode groupNode) {
            JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
            panel.add(new JLabel("Virtual group"), "");
            panel.add(new JLabel(groupNode.name), "growx, wrap");
            panel.add(new JLabel("Source"), "");
            panel.add(new JLabel(groupNode.sourceType.toString()), "growx, wrap");
            panel.add(new JLabel("Editability"), "");
            panel.add(new JLabel("Connection fields are owned by the external source."), "growx, wrap");
            return panel;
        }

        private JPanel virtualServerMainPanel(JFrame frame, ServerNode serverNode) {
            JPanel panel = new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
            panel.add(new JLabel("Virtual server"), "");
            panel.add(new JLabel(serverNode.profile.name()), "growx, wrap");
            panel.add(new JLabel("Endpoint"), "");
            panel.add(new JLabel(serverNode.profile.username() + "@" + serverNode.profile.host() + ":" + serverNode.profile.port()), "growx, wrap");
            panel.add(new JLabel("Source"), "");
            panel.add(new JLabel(serverNode.sourceId), "growx, wrap");
            panel.add(new JLabel("Editability"), "");
            panel.add(new JLabel("Host, port, user, and key path are owned by OpenSSH config."), "growx, wrap");
            JButton connectButton = new JButton("Open Session");
            connectButton.addActionListener(event -> openSession(frame, serverNode));
            panel.add(connectButton, "skip, right");
            return panel;
        }
    }

    /**
     * Provides swing session lifecycle delegate behavior for the surrounding package.
     */
    private final class SwingSessionLifecycleDelegate implements AppMcpSessionLifecycleService.Delegate {

        private final JFrame frame;

        private SwingSessionLifecycleDelegate(JFrame frame) {
            this.frame = frame;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public McpSessionOperationResult open(String profileId, String clientId) {
            Optional<ServerNode> server = findServerById(profileId);
            if (server.isEmpty()) {
                return new McpSessionOperationResult(false, "PROFILE_NOT_FOUND", "", "", profileId, "");
            }
            if (!server.get().profile.mcpAccessPreset()
                                     .allowsControl()) {
                return new McpSessionOperationResult(false, "CAPABILITY_DENIED", "", "", profileId, "");
            }
            SwingUtilities.invokeLater(() -> openSession(frame, server.get()));
            return new McpSessionOperationResult(true, "OPEN_REQUESTED", operationId("open", profileId), "", profileId, "");
        }

        private String operationId(String action, String id) {
            return action + "-" + id + "-" + System.currentTimeMillis();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public McpSessionOperationResult close(String sessionId, String clientId) {
            Optional<ActiveSessionNode> session = findSessionById(sessionId);
            if (session.isEmpty()) {
                return new McpSessionOperationResult(false, "SESSION_NOT_FOUND", "", sessionId, "", "");
            }
            SwingUtilities.invokeLater(() -> {
                session.get().coordinator.disconnect();
                mcpSessionRegistry.remove(session.get().id);
                DefaultMutableTreeNode node = findNode(session.get());
                if (node != null) {
                    treeModel.removeNodeFromParent(node);
                    refreshActionState();
                }
            });
            return new McpSessionOperationResult(true, "CLOSE_REQUESTED", operationId("close", sessionId), sessionId, "", session.get().status.connectionState()
                                                                                                                                              .name());
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public McpSessionOperationResult reconnect(String sessionId, String clientId) {
            Optional<ActiveSessionNode> session = findSessionById(sessionId);
            if (session.isEmpty()) {
                return new McpSessionOperationResult(false, "SESSION_NOT_FOUND", "", sessionId, "", "");
            }
            if (!session.get().coordinator.canReconnect()) {
                return new McpSessionOperationResult(false, "RECONNECT_UNAVAILABLE", "", sessionId, "", session.get().status.connectionState()
                                                                                                                            .name());
            }
            SwingUtilities.invokeLater(() -> session.get().coordinator.reconnect());
            return new McpSessionOperationResult(true, "RECONNECT_REQUESTED", operationId("reconnect", sessionId), sessionId, "", session.get().status.connectionState()
                                                                                                                                                      .name());
        }

        @Override
        public McpSessionOperationResult select(String sessionId, String clientId) {
            Optional<ActiveSessionNode> session = findSessionById(sessionId);
            if (session.isEmpty()) {
                return new McpSessionOperationResult(false, "SESSION_NOT_FOUND", "", sessionId, "", "");
            }
            SwingUtilities.invokeLater(() -> {
                DefaultMutableTreeNode node = findNode(session.get());
                if (node != null) {
                    connectionTree.setSelectionPath(new TreePath(node.getPath()));
                }
            });
            return new McpSessionOperationResult(true, "SELECT_REQUESTED", operationId("select", sessionId), sessionId, "", session.get().status.connectionState()
                                                                                                                                                .name());
        }
    }

    /**
     * Provides visual preview behavior for the surrounding package.
     */
    private final class VisualPreview extends JComponent {
        private static final long serialVersionUID = 1L;
        private final transient TerminalPreferences ancestor;
        private final transient JTextField fontField;
        private final transient JTextField fontSizeField;
        private final transient JComboBox<TerminalThemeName> themeBox;
        private final transient JComboBox<FontRenderingMode> fontRenderingBox;
        private final transient JTextField borderColorField;
        private final transient JTextField borderSizeField;
        private final transient JTextField tintColorField;
        private final transient JTextField tintStrengthField;
        private final Color[] sampleColors = { Color.WHITE, Color.BLACK, new Color(25, 80, 180), new Color(180, 40, 40), new Color(40, 140, 80), new Color(230, 190, 50), new Color(130, 80, 170), new Color(50, 160, 170), new Color(130, 130, 130) };

        private VisualPreview(
                TerminalPreferences ancestor, JTextField fontField, JTextField fontSizeField, JComboBox<TerminalThemeName> themeBox, JComboBox<FontRenderingMode> fontRenderingBox, JTextField borderColorField, JTextField borderSizeField,
                JTextField tintColorField, JTextField tintStrengthField
        ) {
            this.ancestor = ancestor;
            this.fontField = fontField;
            this.fontSizeField = fontSizeField;
            this.themeBox = themeBox;
            this.fontRenderingBox = fontRenderingBox;
            this.borderColorField = borderColorField;
            this.borderSizeField = borderSizeField;
            this.tintColorField = tintColorField;
            this.tintStrengthField = tintStrengthField;
            setPreferredSize(new Dimension(240, 96));
        }

        /**
         * {@inheritDoc}
         */
        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D graphics2d = (Graphics2D) graphics.create();
            try {
                TerminalThemeName themeName = selectedNullable(themeBox);
                if (themeName == null) {
                    themeName = ancestor.theme();
                }
                TerminalTheme theme = themeName == TerminalThemeName.LIGHT ? TerminalTheme.light() : TerminalTheme.dark();
                String fontFamily = blankToNull(fontField.getText());
                if (fontFamily == null) {
                    fontFamily = ancestor.fontFamily();
                }
                FontRenderingMode fontRenderingMode = selectedNullable(fontRenderingBox);
                if (fontRenderingMode == null) {
                    fontRenderingMode = ancestor.fontRenderingMode();
                }
                int fontSize = Optional.ofNullable(optionalIntegerOrNull(fontSizeField.getText()))
                                       .orElse(ancestor.fontSize());
                Color borderColor = parseColor(borderColorField.getText()).or(() -> parseColor(ancestor.borderColor()))
                                                                          .orElse(null);
                int borderSize = Optional.ofNullable(optionalIntegerOrNull(borderSizeField.getText()))
                                         .orElse(Optional.ofNullable(ancestor.borderSize())
                                                         .orElse(0));
                if (borderColor == null) {
                    borderSize = 0;
                }
                Color tint = parseColor(tintColorField.getText()).or(() -> parseColor(ancestor.tintColor()))
                                                                 .orElse(null);
                int strength = Optional.ofNullable(optionalIntegerOrNull(tintStrengthField.getText()))
                                       .orElse(Optional.ofNullable(ancestor.tintStrength())
                                                       .orElse(0));
                int alpha = Math.clamp((int) Math.round(90.0 * Math.clamp(strength, 0, 100) / 100.0), 0, 90);

                graphics2d.setColor(theme.background());
                graphics2d.fillRect(0, 0, getWidth(), getHeight());
                if (borderSize > 0) {
                    graphics2d.setColor(borderColor);
                    graphics2d.fillRect(0, 0, getWidth(), borderSize);
                    graphics2d.fillRect(0, Math.max(0, getHeight() - borderSize), getWidth(), borderSize);
                    graphics2d.fillRect(0, 0, borderSize, getHeight());
                    graphics2d.fillRect(Math.max(0, getWidth() - borderSize), 0, borderSize, getHeight());
                }

                int innerX = borderSize + 6;
                int innerY = borderSize + 6;
                int innerWidth = Math.max(1, getWidth() - borderSize * 2 - 12);
                int innerHeight = Math.max(1, getHeight() - borderSize * 2 - 12);
                int gap = 3;
                int gridWidth = Math.min(78, Math.max(42, innerWidth / 3));
                int cellWidth = Math.max(1, (gridWidth - gap * 4) / 3);
                int cellHeight = Math.max(1, (innerHeight - gap * 4) / 3);
                for (int index = 0; index < sampleColors.length; index++) {
                    int column = index % 3;
                    int row = index / 3;
                    int x = innerX + gap + column * (cellWidth + gap);
                    int y = innerY + gap + row * (cellHeight + gap);
                    graphics2d.setColor(sampleColors[index]);
                    graphics2d.fillRect(x, y, cellWidth, cellHeight);
                    if (tint != null && alpha > 0) {
                        graphics2d.setColor(new Color(tint.getRed(), tint.getGreen(), tint.getBlue(), alpha));
                        graphics2d.fillRect(x, y, cellWidth, cellHeight);
                    }
                    graphics2d.setColor(new Color(80, 80, 80));
                    graphics2d.drawRect(x, y, cellWidth, cellHeight);
                }

                int textX = innerX + gridWidth + 12;
                graphics2d.setFont(new Font(fontFamily, Font.PLAIN, Math.clamp(fontSize, 9, 22)));
                applyFontRendering(graphics2d, fontRenderingMode);
                graphics2d.setColor(theme.foreground());
                graphics2d.drawString("user@prod:~$ tail -f app.log", textX, innerY + 22);
                graphics2d.drawString("WARN deploy window active", textX, innerY + 44);
                graphics2d.drawString("OK   service healthy", textX, innerY + 66);
                if (tint != null && alpha > 0) {
                    graphics2d.setColor(new Color(tint.getRed(), tint.getGreen(), tint.getBlue(), alpha));
                    graphics2d.fillRect(borderSize, borderSize, Math.max(0, getWidth() - borderSize * 2), Math.max(0, getHeight() - borderSize * 2));
                }
            } finally {
                graphics2d.dispose();
            }
        }

        /**
         * Applies the apply font rendering operation to the current state.
         */
        private void applyFontRendering(Graphics2D graphics, FontRenderingMode fontRenderingMode) {
            switch (fontRenderingMode) {
                case NORMAL -> graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
                case ANTIALIAS -> graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                case CLEAR_TYPE -> graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
            }
        }
    }
}
