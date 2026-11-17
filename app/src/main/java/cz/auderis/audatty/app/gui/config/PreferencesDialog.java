package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.config.ConfigurationEditorPanel;

import cz.auderis.audatty.app.session.SystemSleepCoordinator;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.dialog.FontChoice;
import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.dialog.FontChooserDialog;
import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.app.gui.SettingsLabels;
import cz.auderis.audatty.app.gui.SettingsTabs;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.CommandHistorySettings;
import cz.auderis.audatty.settings.McpSettings;
import cz.auderis.audatty.settings.PresentationSettings;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.UiLayoutSettings;
import cz.auderis.corusco.core.form.AbstractObservableCompositeFormModel;
import cz.auderis.corusco.core.form.TextFieldModel;
import cz.auderis.corusco.core.key.FieldKey;
import cz.auderis.corusco.core.key.ResourceKey;
import cz.auderis.corusco.core.meta.OptionDescriptor;
import cz.auderis.corusco.core.problem.Problem;
import cz.auderis.corusco.core.problem.ProblemCode;
import cz.auderis.corusco.core.problem.ProblemSet;
import cz.auderis.corusco.core.problem.ProblemSeverity;
import cz.auderis.corusco.core.problem.ProblemTarget;
import cz.auderis.corusco.core.resource.Resources;
import cz.auderis.corusco.swing.behavior.BehaviorScope;
import cz.auderis.corusco.swing.binding.Binding;
import cz.auderis.corusco.swing.binding.BindingFactory;
import cz.auderis.corusco.swing.binding.SwingEdt;
import cz.auderis.corusco.swing.command.CommandResources;
import cz.auderis.corusco.swing.command.SwingActionAdapter;
import cz.auderis.corusco.swing.dialog.CancelConfirmation;
import cz.auderis.corusco.swing.dialog.FormDialog;
import cz.auderis.corusco.swing.dialog.FormDialogLifecycle;
import cz.auderis.corusco.swing.dialog.FormDialogShell;
import cz.auderis.corusco.swing.dialog.FormDialogValidationBinding;
import cz.auderis.corusco.swing.dialog.ProblemFocusResolver;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Frame;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.lang.reflect.InvocationTargetException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.AbstractAction;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JRootPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.JTextArea;
import javax.swing.UIManager;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Provides the Corusco-backed application preferences dialog.
 */
@Slf4j
public final class PreferencesDialog {

    private static final String DIALOG_TITLE = "Settings";
    private static final Resources RESOURCES = Resources.of(Map.ofEntries(
            resource(ApplicationVisualPreferencesEditResources.TERMINAL_FONT_FAMILY_LABEL, "Font"),
            resource(ApplicationVisualPreferencesEditResources.TERMINAL_FONT_SIZE_LABEL, "Font size"),
            resource(ApplicationVisualPreferencesEditResources.TERMINAL_FONT_FACE_LABEL, "Font style"),
            resource(ApplicationVisualPreferencesEditResources.TERMINAL_PADDING_LABEL, "Terminal padding (px)"),
            resource(ApplicationVisualPreferencesEditResources.THEME_LABEL, "Color scheme"),
            resource(ApplicationVisualPreferencesEditResources.CURSOR_STYLE_LABEL, "Cursor"),
            resource(ApplicationVisualPreferencesEditResources.FONT_RENDERING_MODE_LABEL, "Font rendering"),
            resource(ApplicationVisualPreferencesEditResources.SCROLLBACK_SIZE_LABEL, "Scrollback lines"),
            resource(ApplicationShellPreferencesEditResources.PASTE_POLICY_LABEL, "Paste policy"),
            resource(ApplicationSystemPreferencesEditResources.WAKE_POLICY_LABEL, "After system sleep"),
            resource(ApplicationSystemPreferencesEditResources.GESTURE_INTERVAL_MILLIS_LABEL, "Double-tap interval (ms)"),
            resource(ApplicationSystemPreferencesEditResources.FIRST_CODES_LABEL, "Category 1"),
            resource(ApplicationSystemPreferencesEditResources.SECOND_CODES_LABEL, "Category 2"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_FONT_FAMILY_LABEL, "Title font"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_FONT_SIZE_LABEL, "Title font size"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_FONT_FACE_LABEL, "Title font style"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_FOREGROUND_COLOR_LABEL, "Title foreground"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_BACKGROUND_COLOR_LABEL, "Title background"),
            resource(ApplicationPresentationPreferencesEditResources.SHOW_SPECIAL_KEYS_LABEL, "Show special keys"),
            resource(ApplicationMcpPreferencesEditResources.ENABLED_LABEL, "Enabled"),
            resource(ApplicationMcpPreferencesEditResources.BIND_ADDRESS_LABEL, "Bind address"),
            resource(ApplicationMcpPreferencesEditResources.PORT_LABEL, "Port"),
            resource(ApplicationMcpPreferencesEditResources.AUTHORIZATION_MODE_LABEL, "Authorization"),
            resource(ApplicationMcpPreferencesEditResources.ACCESS_TOKEN_HTTP_HEADER_LABEL, "Token HTTP header"),
            resource(ApplicationPreferencesActionsActions.CHOOSE_TERMINAL_FONT_TEXT, "Choose"),
            resource(ApplicationPreferencesActionsActions.CHOOSE_TITLE_FONT_TEXT, "Choose"),
            resource(ApplicationPreferencesActionsActions.CHOOSE_TITLE_FOREGROUND_COLOR_TEXT, "Choose"),
            resource(ApplicationPreferencesActionsActions.CHOOSE_TITLE_BACKGROUND_COLOR_TEXT, "Choose"),
            resource(FormDialog.OK_TEXT, "Save"),
            resource(FormDialog.CANCEL_TEXT, "Cancel")
    ));
    private static final CommandResources COMMAND_RESOURCES = key -> RESOURCES.resolve(key, key.id());

    /**
     * Shows the application preferences dialog.
     */
    public Optional<ApplicationSettings> show(Frame owner, ApplicationSettings settings) {
        return show(owner, settings, null);
    }

    public Optional<ApplicationSettings> show(Frame owner, ApplicationSettings settings,
                                       ConfigurationEditorPanel.SequenceEditor catalog) {
        AtomicReference<Optional<ApplicationSettings>> result = new AtomicReference<>(Optional.empty());
        runOnEdt(() -> result.set(showOnEdt(owner, settings, catalog)));
        return result.get();
    }

    /**
     * Creates the tabbed content panel for tests and non-modal inspection.
     */
    JTabbedPane contentPanel() {
        AtomicReference<JTabbedPane> tabs = new AtomicReference<>();
        runOnEdt(() -> tabs.set(new PreferencesView(RESOURCES).tabbedPane()));
        return tabs.get();
    }

    private Optional<ApplicationSettings> showOnEdt(Frame owner, ApplicationSettings settings,
                                                     ConfigurationEditorPanel.SequenceEditor catalog) {
        SwingEdt.requireEdt();
        log.trace("Showing application preferences dialog");
        ApplicationSettings effective = settings == null ? ApplicationSettings.defaults() : settings;
        PreferencesView view = new PreferencesView(RESOURCES);
        if (catalog != null) view.tabs.addPage("Input Sequences", catalog.view(), false);
        Optional<ApplicationSettings> accepted;
        try (var session = ApplicationPreferencesSession.from(effective);
             var controller = new FormDialog<>(session, view,
                     () -> session.state().value().dirty() || catalog != null && catalog.hasDraft(), confirmDiscard(owner));
             var shell = FormDialogShell.create(owner, DIALOG_TITLE, controller);
             var lifecycle = FormDialogLifecycle.of(controller)) {
            BehaviorScope formScope = lifecycle.addBinding(new BehaviorScope());
            ApplicationVisualPreferencesEditBindings.install(view, session.visual(), formScope);
            ApplicationShellPreferencesEditBindings.install(view, session.shell(), formScope);
            ApplicationWorkspacePreferencesEditBindings.install(view, session.workspace(), formScope);
            ApplicationSystemPreferencesEditBindings.install(view, session.system(), formScope);
            ApplicationPresentationPreferencesEditBindings.install(view, session.presentation(), formScope);
            ApplicationMcpPreferencesEditBindings.install(view, session.mcp(), formScope);

            shell.dialog().getContentPane().setPreferredSize(new Dimension(680, 420));
            shell.dialog().setResizable(true);
            shell.dialog().pack();
            shell.dialog()
                 .setLocationRelativeTo(owner);

            FormDialogValidationBinding validation = lifecycle.addBinding(
                    FormDialogValidationBinding.install(controller, view.validationSummary(), view.problemFocusResolver()));
            view.installDialogBindings(shell, controller, validation, lifecycle, catalog);
            view.updateFontGuidance();
            accepted = shell.showModal().acceptedValue();
        } finally {
            if (catalog != null) catalog.discardDraft();
        }
        accepted.ifPresent(updated -> log.info(
                "Application preferences accepted mcpEnabled={} presentationSpecialKeys={} fontFamily={} fontSize={}",
                updated.mcpSettings().enabled(),
                updated.presentationSettings().showSpecialKeys(),
                updated.terminalPreferences().fontFamily(),
                updated.terminalPreferences().fontSize()));
        if (accepted.isEmpty()) {
            log.debug("Application preferences dialog cancelled");
        }
        return accepted;
    }

    private static CancelConfirmation confirmDiscard(Frame owner) {
        return () -> JOptionPane.YES_OPTION == ResizableOptionPane.showConfirmDialog(
                owner,
                "Discard unsaved preference changes?",
                DIALOG_TITLE,
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
    }

    private static Map.Entry<String, Object> resource(ResourceKey<String> key, String value) {
        return Map.entry(key.id(), value);
    }

    private static String resolve(ResourceKey<String> key) {
        return RESOURCES.resolve(key, key.id());
    }

    private static void runOnEdt(Runnable work) {
        if (SwingUtilities.isEventDispatchThread()) {
            work.run();
            return;
        }
        try {
            SwingUtilities.invokeAndWait(work);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while showing preferences dialog", exception);
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException("Unable to show preferences dialog", cause);
        }
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    private static String blankToNull(String text) {
        String value = text == null ? "" : text.trim();
        return value.isEmpty() ? null : value;
    }

    private static String trim(String text) {
        return text == null ? "" : text.trim();
    }

    static final class ApplicationPreferencesSession extends AbstractObservableCompositeFormModel<ApplicationSettings> {

        private final ApplicationSettings original;
        private final ApplicationVisualPreferencesEditFormModel visual;
        private final ApplicationShellPreferencesEditFormModel shell;
        private final ApplicationWorkspacePreferencesEditFormModel workspace;
        private final ApplicationSystemPreferencesEditFormModel system;
        private final ApplicationPresentationPreferencesEditFormModel presentation;
        private final ApplicationMcpPreferencesEditFormModel mcp;

        private ApplicationPreferencesSession(
                ApplicationSettings original,
                ApplicationVisualPreferencesEditFormModel visual,
                ApplicationShellPreferencesEditFormModel shell,
                ApplicationWorkspacePreferencesEditFormModel workspace,
                ApplicationSystemPreferencesEditFormModel system,
                ApplicationPresentationPreferencesEditFormModel presentation,
                ApplicationMcpPreferencesEditFormModel mcp
        ) {
            super(visual, shell, workspace, system, presentation, mcp);
            this.original = original;
            this.visual = visual;
            this.shell = shell;
            this.workspace = workspace;
            this.system = system;
            this.presentation = presentation;
            this.mcp = mcp;
        }

        static ApplicationPreferencesSession from(ApplicationSettings settings) {
            TerminalPreferences terminal = settings.terminalPreferences();
            PresentationSettings presentationSettings = settings.presentationSettings();
            McpSettings mcpSettings = settings.mcpSettings();
            var layout = settings.uiLayoutSettings();
            var chrome = layout.chromeBeforeCompact() == null ? layout.chromeVisibility() : layout.chromeBeforeCompact();
            return new ApplicationPreferencesSession(
                    settings,
                    new ApplicationVisualPreferencesEditFormModel(new ApplicationVisualPreferencesEdit(
                            terminal.fontFamily(),
                            terminal.fontSize(),
                            nullToEmpty(terminal.fontFace()),
                            terminal.theme(),
                            terminal.cursorStyle(),
                            terminal.fontRenderingMode(),
                            terminal.scrollbackSize(), terminal.padding())),
                    new ApplicationShellPreferencesEditFormModel(new ApplicationShellPreferencesEdit(terminal.pastePolicy())),
                    new ApplicationWorkspacePreferencesEditFormModel(new ApplicationWorkspacePreferencesEdit(
                            chrome.manager(), chrome.detailedStatus(),
                            layout.rememberConnectionTreeExpansion(), layout.showFirstOpenSshAliasOnly())),
                    new ApplicationSystemPreferencesEditFormModel(ApplicationSystemPreferencesEdit.from(settings.systemPreferences())),
                    new ApplicationPresentationPreferencesEditFormModel(new ApplicationPresentationPreferencesEdit(
                            presentationSettings.titleFontFamily(),
                            presentationSettings.titleFontSize(),
                            nullToEmpty(presentationSettings.titleFontFace()),
                            nullToEmpty(presentationSettings.titleForegroundColor()),
                            nullToEmpty(presentationSettings.titleBackgroundColor()),
                            presentationSettings.showSpecialKeys())),
                    new ApplicationMcpPreferencesEditFormModel(new ApplicationMcpPreferencesEdit(
                            mcpSettings.enabled(),
                            mcpSettings.bindAddress(),
                            mcpSettings.port(),
                            mcpSettings.authorizationMode(),
                            mcpSettings.accessTokenHttpHeader())));
        }

        ApplicationWorkspacePreferencesEditFormModel workspace() {
            return workspace;
        }

        ApplicationSystemPreferencesEditFormModel system() {
            return system;
        }

        ApplicationVisualPreferencesEditFormModel visual() {
            return visual;
        }

        ApplicationShellPreferencesEditFormModel shell() {
            return shell;
        }

        ApplicationPresentationPreferencesEditFormModel presentation() {
            return presentation;
        }

        ApplicationMcpPreferencesEditFormModel mcp() {
            return mcp;
        }

        @Override
        protected ApplicationSettings createResult() {
            ApplicationVisualPreferencesEdit visualResult = visual.toResult();
            ApplicationShellPreferencesEdit shellResult = shell.toResult();
            ApplicationWorkspacePreferencesEdit workspaceResult = workspace.toResult();
            ApplicationPresentationPreferencesEdit presentationResult = presentation.toResult();
            ApplicationMcpPreferencesEdit mcpResult = mcp.toResult();
            TerminalPreferences currentTerminal = original.terminalPreferences();
            TerminalPreferences terminalPreferences = new TerminalPreferences(
                    trim(visualResult.terminalFontFamily()),
                    visualResult.terminalFontSize(),
                    visualResult.theme(),
                    visualResult.cursorStyle(),
                    visualResult.fontRenderingMode(),
                    visualResult.scrollbackSize(),
                    shellResult.pastePolicy(),
                    currentTerminal.borderColor(),
                    currentTerminal.borderSize(),
                    currentTerminal.tintColor(),
                    currentTerminal.tintStrength(),
                    currentTerminal.parserPluginId(), visualResult.terminalPadding(), blankToNull(visualResult.terminalFontFace()),
                    currentTerminal.shellTimeout());
            PresentationSettings presentationSettings = new PresentationSettings(
                    trim(presentationResult.titleFontFamily()),
                    presentationResult.titleFontSize(),
                    blankToNull(presentationResult.titleForegroundColor()),
                    blankToNull(presentationResult.titleBackgroundColor()),
                    presentationResult.showSpecialKeys(), blankToNull(presentationResult.titleFontFace()));
            McpSettings mcpSettings = new McpSettings(
                    mcpResult.enabled(),
                    trim(mcpResult.bindAddress()),
                    mcpResult.port(),
                    mcpResult.authorizationMode(),
                    trim(mcpResult.accessTokenHttpHeader()));
            return new ApplicationSettings(
                    original.applicationName(),
                    original.lastHost(),
                    original.lastPort(),
                    original.lastUsername(),
                    original.lastPrivateKeyFile(),
                    terminalPreferences.scrollbackSize(),
                    terminalPreferences,
                    original.configurationTree(),
                    mcpSettings,
                    original.inputSequences(),
                    presentationSettings,
                    original.sensitiveTextEntries())
                    .withUiLayoutSettings(workspaceLayout(original.uiLayoutSettings(), workspaceResult))
                    .withSystemPreferences(system.toResult().toPreferences()
                            .withSessionAttention(original.systemPreferences().sessionAttention()));
        }

        @Override
        protected ProblemSet validationProblems() {
            return exitCodeProblems(system.firstCodes).addAll(exitCodeProblems(system.secondCodes));
        }

        private static ProblemSet exitCodeProblems(TextFieldModel<ApplicationSystemPreferencesEdit, String> field) {
            try {
                new CommandHistorySettings.ExitHighlight(field.value(), "#000000");
                return ProblemSet.empty();
            } catch (IllegalArgumentException invalidCodes) {
                return ProblemSet.of(Problem.validation(ProblemCode.of("preferences/application/system/exit-codes"),
                        ProblemSeverity.ERROR, new ProblemTarget.Field<>(field.fieldKey()),
                        "Enter comma-separated exit codes or ascending ranges from 0 to 255."));
            }
        }

        private static UiLayoutSettings workspaceLayout(UiLayoutSettings layout, ApplicationWorkspacePreferencesEdit preferences) {
            var previous = layout.chromeBeforeCompact() == null ? layout.chromeVisibility() : layout.chromeBeforeCompact();
            var normal = new UiLayoutSettings.ChromeVisibility(preferences.connectionsVisible(), preferences.statusBarVisible(),
                    previous.sessionToolbar());
            boolean compact = layout.chromeBeforeCompact() != null;
            return layout.withWorkspacePreferences(preferences.rememberTreeExpansion(), preferences.firstOpenSshAliasOnly(),
                    compact ? layout.chromeVisibility() : normal, compact ? normal : null);
        }
    }

    private static final class PreferencesView extends JPanel
            implements ApplicationVisualPreferencesEditView,
            ApplicationShellPreferencesEditView,
            ApplicationWorkspacePreferencesEditView,
            ApplicationSystemPreferencesEditView,
            ApplicationPresentationPreferencesEditView,
            ApplicationMcpPreferencesEditView {

        private static final long serialVersionUID = 1L;
        private static final KeyStroke ESCAPE = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        private static final String ESCAPE_ACTION_KEY = "audatty.preferences.cancel";

        private final transient Resources resources;
        private final SettingsTabs tabs = new SettingsTabs();
        private final JLabel validationSummary = new JLabel();
        private final JTextField terminalFontFamily = new JTextField(18);
        private final JTextField terminalFontSize = new JTextField(6);
        private final JTextField terminalFontFace = new JTextField(18);
        private final JTextArea terminalFontGuidance = new JTextArea();
        private final JComponent theme = radioPanel(ApplicationVisualPreferencesEditOptions.THEME_DESCRIPTORS);
        private final JComponent cursorStyle = radioPanel(ApplicationVisualPreferencesEditOptions.CURSOR_STYLE_DESCRIPTORS);
        private final JComponent fontRenderingMode = radioPanel(ApplicationVisualPreferencesEditOptions.FONT_RENDERING_MODE_DESCRIPTORS);
        private final JTextField scrollbackSize = new JTextField(8);
        private final JTextField terminalPadding = new JTextField(8);
        private final JComponent pastePolicy = radioPanel(ApplicationShellPreferencesEditOptions.PASTE_POLICY_DESCRIPTORS);
        private final JCheckBox connectionsVisible = new JCheckBox("Show Connections");
        private final JCheckBox statusBarVisible = new JCheckBox("Show status bar");
        private final JCheckBox rememberTreeExpansion = new JCheckBox("Remember expanded branches");
        private final JCheckBox firstOpenSshAliasOnly = new JCheckBox("Show one alias per OpenSSH host");
        private final JComponent wakePolicy = radioPanel(ApplicationSystemPreferencesEditOptions.WAKE_POLICY_DESCRIPTORS);
        private final JTextField gestureIntervalMillis = new JTextField(6);
        private final JTextField firstCodes = new JTextField(18);
        private final JTextField firstColor = new JTextField(8);
        private final JTextField secondCodes = new JTextField(18);
        private final JTextField secondColor = new JTextField(8);
        private final JTextField titleFontFamily = new JTextField(18);
        private final JTextField titleFontSize = new JTextField(6);
        private final JTextField titleFontFace = new JTextField(18);
        private final JTextField titleForegroundColor = new JTextField(8);
        private final JTextField titleBackgroundColor = new JTextField(8);
        private final JCheckBox showSpecialKeys = new JCheckBox();
        private final JCheckBox mcpEnabled = new JCheckBox();
        private final JTextField mcpBindAddress = new JTextField(16);
        private final JTextField mcpPort = new JTextField(6);
        private final JComponent mcpAuthorizationMode = radioPanel(ApplicationMcpPreferencesEditOptions.AUTHORIZATION_MODE_DESCRIPTORS);
        private final JTextField mcpAccessTokenHttpHeader = new JTextField(24);
        private final JButton saveButton = new JButton(resolve(FormDialog.OK_TEXT));
        private final JButton cancelButton = new JButton(resolve(FormDialog.CANCEL_TEXT));

        PreferencesView(Resources resources) {
            super(new BorderLayout());
            this.resources = resources;
            terminalFontFamily.setEditable(false);
            terminalFontFace.setEditable(false);
            terminalFontFace.putClientProperty("JTextField.placeholderText", "Regular");
            titleFontFamily.setEditable(false);
            titleFontFace.setEditable(false);
            titleFontFace.putClientProperty("JTextField.placeholderText", "Bold");
            tabs.addPage("Appearance", visualPanel(), true);
            tabs.addPage("Terminal", shellPanel(), true);
            tabs.addPage("Workspace", workspacePanel(), true);
            tabs.addPage("System", systemPanel(), true);
            tabs.addPage("Presentation", presentationPanel(), true);
            tabs.addPage("AI Access", mcpPanel(), true);
            add(tabs, BorderLayout.CENTER);
            add(buttonPanel(), BorderLayout.SOUTH);
        }

        JTabbedPane tabbedPane() {
            return tabs;
        }

        JLabel validationSummary() {
            return validationSummary;
        }

        void installDialogBindings(
                FormDialogShell<ApplicationPreferencesSession, ApplicationSettings> shell,
                FormDialog<ApplicationPreferencesSession, ApplicationSettings> controller,
                FormDialogValidationBinding validation,
                FormDialogLifecycle lifecycle,
                ConfigurationEditorPanel.SequenceEditor catalog
        ) {
            lifecycle.addBinding(BindingFactory.enabled(saveButton, controller.okCommand().enabled()));
            lifecycle.addBinding(BindingFactory.enabled(cancelButton, controller.cancelCommand().enabled()));
            addButtonAction(lifecycle, saveButton, event -> {
                if (catalog != null && !catalog.canLeave()) {
                    tabs.reveal(catalog.view());
                    return;
                }
                if (!shell.accept()) {
                    validation.focusFirstProblem();
                }
            });
            addButtonAction(lifecycle, cancelButton, event -> shell.cancel());
            lifecycle.addBinding(escapeBinding(shell.dialog().getRootPane(), shell));
            lifecycle.addBinding(defaultButtonBinding(shell.dialog().getRootPane(), saveButton));
        }

        ProblemFocusResolver problemFocusResolver() {
            Map<FieldKey<?, ?>, JComponent> targets = new LinkedHashMap<>();
            targets.put(ApplicationVisualPreferencesEditFields.TERMINAL_FONT_FAMILY.asFieldKey(), terminalFontFamily);
            targets.put(ApplicationVisualPreferencesEditFields.TERMINAL_FONT_SIZE.asFieldKey(), terminalFontSize);
            targets.put(ApplicationVisualPreferencesEditFields.THEME, theme);
            targets.put(ApplicationVisualPreferencesEditFields.CURSOR_STYLE, cursorStyle);
            targets.put(ApplicationVisualPreferencesEditFields.FONT_RENDERING_MODE, fontRenderingMode);
            targets.put(ApplicationVisualPreferencesEditFields.SCROLLBACK_SIZE.asFieldKey(), scrollbackSize);
            targets.put(ApplicationVisualPreferencesEditFields.TERMINAL_PADDING.asFieldKey(), terminalPadding);
            targets.put(ApplicationShellPreferencesEditFields.PASTE_POLICY, pastePolicy);
            targets.put(ApplicationSystemPreferencesEditFields.FIRST_CODES.asFieldKey(), firstCodes);
            targets.put(ApplicationSystemPreferencesEditFields.GESTURE_INTERVAL_MILLIS.asFieldKey(), gestureIntervalMillis);
            targets.put(ApplicationSystemPreferencesEditFields.FIRST_COLOR.asFieldKey(), firstColor);
            targets.put(ApplicationSystemPreferencesEditFields.SECOND_CODES.asFieldKey(), secondCodes);
            targets.put(ApplicationSystemPreferencesEditFields.SECOND_COLOR.asFieldKey(), secondColor);
            targets.put(ApplicationPresentationPreferencesEditFields.TITLE_FONT_FAMILY.asFieldKey(), titleFontFamily);
            targets.put(ApplicationPresentationPreferencesEditFields.TITLE_FONT_SIZE.asFieldKey(), titleFontSize);
            targets.put(ApplicationPresentationPreferencesEditFields.TITLE_FOREGROUND_COLOR.asFieldKey(), titleForegroundColor);
            targets.put(ApplicationPresentationPreferencesEditFields.TITLE_BACKGROUND_COLOR.asFieldKey(), titleBackgroundColor);
            targets.put(ApplicationPresentationPreferencesEditFields.SHOW_SPECIAL_KEYS, showSpecialKeys);
            targets.put(ApplicationMcpPreferencesEditFields.ENABLED, mcpEnabled);
            targets.put(ApplicationMcpPreferencesEditFields.BIND_ADDRESS.asFieldKey(), mcpBindAddress);
            targets.put(ApplicationMcpPreferencesEditFields.PORT.asFieldKey(), mcpPort);
            targets.put(ApplicationMcpPreferencesEditFields.AUTHORIZATION_MODE, mcpAuthorizationMode);
            targets.put(ApplicationMcpPreferencesEditFields.ACCESS_TOKEN_HTTP_HEADER.asFieldKey(), mcpAccessTokenHttpHeader);
            var resolver = ProblemFocusResolver.fieldTargets(targets);
            return problem -> resolver.resolve(problem).map(field -> {
                tabs.reveal(field);
                return field;
            });
        }

        @Override
        public JTextField terminalFontFamilyField() {
            return terminalFontFamily;
        }

        @Override
        public JTextField terminalFontSizeField() {
            return terminalFontSize;
        }

        @Override
        public JTextField terminalFontFaceField() {
            return terminalFontFace;
        }

        @Override public JComponent themeGroup() { return theme; }
        @Override public JCheckBox connectionsVisibleBox() { return connectionsVisible; }
        @Override public JCheckBox statusBarVisibleBox() { return statusBarVisible; }
        @Override public JCheckBox rememberTreeExpansionBox() { return rememberTreeExpansion; }
        @Override public JCheckBox firstOpenSshAliasOnlyBox() { return firstOpenSshAliasOnly; }
        @Override public JComponent wakePolicyGroup() { return wakePolicy; }
        @Override public JTextField gestureIntervalMillisField() { return gestureIntervalMillis; }
        @Override public JTextField firstCodesField() { return firstCodes; }
        @Override public JTextField firstColorField() { return firstColor; }
        @Override public JTextField secondCodesField() { return secondCodes; }
        @Override public JTextField secondColorField() { return secondColor; }

        @Override
        public JComponent cursorStyleGroup() {
            return cursorStyle;
        }

        @Override
        public JComponent fontRenderingModeGroup() {
            return fontRenderingMode;
        }

        @Override
        public JTextField scrollbackSizeField() {
            return scrollbackSize;
        }

        @Override public JTextField terminalPaddingField() { return terminalPadding; }

        @Override
        public JComponent pastePolicyGroup() {
            return pastePolicy;
        }

        @Override
        public JTextField titleFontFamilyField() {
            return titleFontFamily;
        }

        @Override
        public JTextField titleFontSizeField() {
            return titleFontSize;
        }

        @Override
        public JTextField titleFontFaceField() {
            return titleFontFace;
        }

        @Override
        public JTextField titleForegroundColorField() {
            return titleForegroundColor;
        }

        @Override
        public JTextField titleBackgroundColorField() {
            return titleBackgroundColor;
        }

        @Override
        public JCheckBox showSpecialKeysBox() {
            return showSpecialKeys;
        }

        @Override
        public JCheckBox enabledBox() {
            return mcpEnabled;
        }

        @Override
        public JTextField bindAddressField() {
            return mcpBindAddress;
        }

        @Override
        public JTextField portField() {
            return mcpPort;
        }

        @Override
        public JComponent authorizationModeGroup() {
            return mcpAuthorizationMode;
        }

        @Override
        public JTextField accessTokenHttpHeaderField() {
            return mcpAccessTokenHttpHeader;
        }

        private JPanel visualPanel() {
            JPanel panel = sectionPanel();
            addRow(panel, ApplicationVisualPreferencesEditResources.TERMINAL_FONT_FAMILY_LABEL,
                    fontFieldPanel(terminalFontFamily, ApplicationPreferencesActionsActions.chooseTerminalFontCommand(actions())));
            addRow(panel, ApplicationVisualPreferencesEditResources.TERMINAL_FONT_SIZE_LABEL, terminalFontSize);
            addRow(panel, ApplicationVisualPreferencesEditResources.TERMINAL_FONT_FACE_LABEL, terminalFontFace);
            terminalFontGuidance.setEditable(false);
            terminalFontGuidance.setOpaque(false);
            terminalFontGuidance.setLineWrap(true);
            terminalFontGuidance.setWrapStyleWord(true);
            terminalFontGuidance.setFont(UIManager.getFont("Label.font"));
            terminalFontGuidance.setVisible(false);
            panel.add(terminalFontGuidance, "span 2, growx, wmin 0, hidemode 3, wrap");
            addRow(panel, ApplicationVisualPreferencesEditResources.TERMINAL_PADDING_LABEL, terminalPadding);
            addRow(panel, ApplicationVisualPreferencesEditResources.THEME_LABEL, theme);
            addRow(panel, ApplicationVisualPreferencesEditResources.CURSOR_STYLE_LABEL, cursorStyle);
            addRow(panel, ApplicationVisualPreferencesEditResources.FONT_RENDERING_MODE_LABEL, fontRenderingMode);
            return panel;
        }

        private JPanel shellPanel() {
            JPanel panel = sectionPanel();
            addRow(panel, ApplicationVisualPreferencesEditResources.SCROLLBACK_SIZE_LABEL, scrollbackSize);
            addRow(panel, ApplicationShellPreferencesEditResources.PASTE_POLICY_LABEL, pastePolicy);
            return panel;
        }

        private JPanel workspacePanel() {
            var panel = new JPanel(new MigLayout(GuiLayouts.FORM_INSETS + ", wrap 1", "[grow]", ""));
            panel.setOpaque(false);
            panel.add(sectionTitle("Panels in normal mode"));
            panel.add(connectionsVisible);
            panel.add(statusBarVisible);
            panel.add(sectionTitle("Connection tree"), "gaptop 14");
            panel.add(rememberTreeExpansion);
            panel.add(firstOpenSshAliasOnly);
            return panel;
        }

        private static JLabel sectionTitle(String title) {
            var label = new JLabel(title);
            label.setFont(label.getFont().deriveFont(Font.BOLD));
            return label;
        }

        private JPanel systemPanel() {
            var panel = sectionPanel();
            wakePolicy.setLayout(new MigLayout("insets 0, wrap 1", "", "[]0[]0[]"));
            addRow(panel, ApplicationSystemPreferencesEditResources.WAKE_POLICY_LABEL, wakePolicy);
            addRow(panel, ApplicationSystemPreferencesEditResources.GESTURE_INTERVAL_MILLIS_LABEL, gestureIntervalMillis);
            if (!SystemSleepCoordinator.isSupported()) {
                panel.add(new JLabel(SystemSleepCoordinator.UNAVAILABLE), "skip 1, wmin 0, wrap");
            }
            panel.add(sectionTitle("Command History timestamp colors"), "span, gaptop 12, wrap");
            addExitHighlight(panel, ApplicationSystemPreferencesEditResources.FIRST_CODES_LABEL, firstCodes, firstColor);
            addExitHighlight(panel, ApplicationSystemPreferencesEditResources.SECOND_CODES_LABEL, secondCodes, secondColor);
            panel.add(new JLabel("Use codes or ranges such as 3, 128-255. Leave codes blank to disable a category."),
                    "span, wmin 0, wrap");
            return panel;
        }

        private void addExitHighlight(JPanel panel, ResourceKey<String> labelKey, JTextField codes, JTextField color) {
            var caption = resources.require(labelKey);
            var label = new JLabel(caption);
            label.setLabelFor(codes);
            codes.getAccessibleContext().setAccessibleName(caption + " exit codes");
            color.getAccessibleContext().setAccessibleName(caption + " timestamp color");
            var fields = new JPanel(GuiLayouts.inlineField());
            fields.setOpaque(false);
            fields.add(codes, "growx");
            fields.add(color);
            var choose = new JButton("Color…");
            choose.getAccessibleContext().setAccessibleName("Choose " + caption.toLowerCase(java.util.Locale.ROOT) + " color");
            choose.addActionListener(_ -> chooseColor(color));
            fields.add(choose);
            panel.add(label);
            panel.add(fields, "growx, wmin 0, wrap");
        }

        private JPanel presentationPanel() {
            JPanel panel = sectionPanel();
            addRow(panel, ApplicationPresentationPreferencesEditResources.TITLE_FONT_FAMILY_LABEL,
                    fontFieldPanel(titleFontFamily, ApplicationPreferencesActionsActions.chooseTitleFontCommand(actions())));
            addRow(panel, ApplicationPresentationPreferencesEditResources.TITLE_FONT_SIZE_LABEL, titleFontSize);
            addRow(panel, ApplicationPresentationPreferencesEditResources.TITLE_FONT_FACE_LABEL, titleFontFace);
            addRow(panel, ApplicationPresentationPreferencesEditResources.TITLE_FOREGROUND_COLOR_LABEL,
                    colorFieldPanel(titleForegroundColor, ApplicationPreferencesActionsActions.chooseTitleForegroundColorCommand(actions())));
            addRow(panel, ApplicationPresentationPreferencesEditResources.TITLE_BACKGROUND_COLOR_LABEL,
                    colorFieldPanel(titleBackgroundColor, ApplicationPreferencesActionsActions.chooseTitleBackgroundColorCommand(actions())));
            addRow(panel, ApplicationPresentationPreferencesEditResources.SHOW_SPECIAL_KEYS_LABEL, showSpecialKeys);
            return panel;
        }

        private JPanel mcpPanel() {
            JPanel panel = sectionPanel();
            addRow(panel, ApplicationMcpPreferencesEditResources.ENABLED_LABEL, mcpEnabled);
            addRow(panel, ApplicationMcpPreferencesEditResources.BIND_ADDRESS_LABEL, mcpBindAddress);
            addRow(panel, ApplicationMcpPreferencesEditResources.PORT_LABEL, mcpPort);
            addRow(panel, ApplicationMcpPreferencesEditResources.AUTHORIZATION_MODE_LABEL, mcpAuthorizationMode);
            addRow(panel, ApplicationMcpPreferencesEditResources.ACCESS_TOKEN_HTTP_HEADER_LABEL, mcpAccessTokenHttpHeader);
            panel.add(new JLabel("Changes take effect after restart."), "skip, wrap");
            panel.add(new JLabel("Manage permanent and temporary tokens in Tools > AI Access > MCP Status."), "skip, wrap");
            return panel;
        }

        private JPanel buttonPanel() {
            JPanel panel = new JPanel(new MigLayout("insets 8, fillx", "[grow][][pref!][pref!]", "[]"));
            validationSummary.setForeground(new Color(180, 32, 32));
            panel.add(validationSummary, "growx");
            panel.add(new JLabel(), "growx");
            panel.add(saveButton);
            panel.add(cancelButton);
            return panel;
        }

        private JPanel sectionPanel() {
            var panel = new JPanel(GuiLayouts.settingsForm("[left]16[0,grow,fill]"));
            panel.setOpaque(false);
            return panel;
        }

        private void addRow(JPanel panel, ResourceKey<String> labelKey, JComponent component) {
            var label = new JLabel(resources.require(labelKey));
            label.setLabelFor(component);
            panel.add(label);
            String width = component instanceof JTextField text && text.getColumns() <= 8 ? ", wmax 104" : "";
            panel.add(component, "growx, left, wmin 0" + width + ", wrap");
        }

        private JPanel fontFieldPanel(JTextField field, cz.auderis.corusco.core.command.Command command) {
            JPanel panel = new JPanel(GuiLayouts.inlineField());
            panel.setOpaque(false);
            panel.add(field, "growx");
            panel.add(new JButton(new SwingActionAdapter(command, COMMAND_RESOURCES)));
            return panel;
        }

        private JPanel colorFieldPanel(JTextField field, cz.auderis.corusco.core.command.Command command) {
            JPanel panel = new JPanel(GuiLayouts.inlineField());
            panel.setOpaque(false);
            panel.add(field, "growx");
            panel.add(new JButton(new SwingActionAdapter(command, COMMAND_RESOURCES)));
            return panel;
        }

        private ApplicationPreferencesActions actions() {
            return new ApplicationPreferencesActions(
                    () -> {
                        chooseFont(terminalFontFamily, terminalFontFace, terminalFontSize, Font.PLAIN, 14, 72, true);
                        updateFontGuidance();
                    },
                    () -> chooseFont(titleFontFamily, titleFontFace, titleFontSize, Font.BOLD, 28, 96, false),
                    () -> chooseColor(titleForegroundColor),
                    () -> chooseColor(titleBackgroundColor));
        }

        private static JComponent radioPanel(List<? extends OptionDescriptor<?>> options) {
            JPanel panel = new JPanel(new MigLayout("insets 0, flowx", "", ""));
            panel.setOpaque(false);
            ButtonGroup group = new ButtonGroup();
            for (OptionDescriptor<?> option : options) {
                JRadioButton button = new JRadioButton(SettingsLabels.choice(option.value()));
                button.setOpaque(false);
                button.setActionCommand(option.key().id());
                group.add(button);
                panel.add(button);
            }
            return panel;
        }

        private static void chooseFont(JTextField family, JTextField face, JTextField size,
                                       int defaultStyle, int defaultSize, int maximum, boolean fixedWidth) {
            int pointSize;
            try {
                pointSize = Integer.parseInt(size.getText().strip());
            } catch (NumberFormatException ignored) {
                pointSize = defaultSize;
            }
            var initial = new FontChoice(family.getText(), blankToNull(face.getText()), pointSize);
            FontChoice chosen = fixedWidth ? FontChooserDialog.chooseFixedWidth(family, initial, 6, maximum)
                    : FontChooserDialog.choose(family, initial, defaultStyle, 6, maximum);
            if (chosen != null) {
                family.setText(chosen.family());
                face.setText(nullToEmpty(chosen.face()));
                size.setText(Integer.toString(chosen.size()));
            }
        }

        private void updateFontGuidance() {
            var choice = new FontChoice(terminalFontFamily.getText(), blankToNull(terminalFontFace.getText()), 14);
            String guidance = FixedWidthFonts.resolve(choice).guidance();
            terminalFontGuidance.setText(guidance);
            terminalFontGuidance.setVisible(guidance != null);
        }

        private static void chooseColor(JTextField target) {
            Color current = parseColor(target.getText()).orElse(Color.WHITE);
            Color selected = ResizableOptionPane.chooseColor(target, "Choose Color", current);
            if (selected != null) {
                target.setText(String.format("#%02X%02X%02X", selected.getRed(), selected.getGreen(), selected.getBlue()));
            }
        }

        private static Optional<Color> parseColor(String text) {
            if (text == null || text.isBlank() || !text.matches("#[0-9a-fA-F]{6}")) {
                return Optional.empty();
            }
            return Optional.of(Color.decode(text));
        }

        private static void addButtonAction(FormDialogLifecycle lifecycle, JButton button, ActionListener listener) {
            button.addActionListener(listener);
            lifecycle.addBinding(() -> button.removeActionListener(listener));
        }

        private static Binding defaultButtonBinding(JRootPane rootPane, JButton defaultButton) {
            JButton previousButton = rootPane.getDefaultButton();
            rootPane.setDefaultButton(defaultButton);
            return () -> rootPane.setDefaultButton(previousButton);
        }

        private static Binding escapeBinding(
                JRootPane rootPane,
                FormDialogShell<ApplicationPreferencesSession, ApplicationSettings> shell
        ) {
            Object previousInput = rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(ESCAPE);
            javax.swing.Action previousAction = rootPane.getActionMap().get(ESCAPE_ACTION_KEY);
            rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(ESCAPE, ESCAPE_ACTION_KEY);
            rootPane.getActionMap().put(ESCAPE_ACTION_KEY, new AbstractAction() {
                private static final long serialVersionUID = 1L;

                @Override
                public void actionPerformed(ActionEvent event) {
                    shell.cancel();
                }
            });
            return () -> {
                if (previousInput == null) {
                    rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).remove(ESCAPE);
                } else {
                    rootPane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(ESCAPE, previousInput);
                }
                if (previousAction == null) {
                    rootPane.getActionMap().remove(ESCAPE_ACTION_KEY);
                } else {
                    rootPane.getActionMap().put(ESCAPE_ACTION_KEY, previousAction);
                }
            };
        }

    }

}
