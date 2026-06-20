package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.McpSettings;
import cz.auderis.audatty.settings.PresentationSettings;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.corusco.core.dialog.DialogResult;
import cz.auderis.corusco.core.form.AbstractCompositeFormModel;
import cz.auderis.corusco.core.key.FieldKey;
import cz.auderis.corusco.core.key.ResourceKey;
import cz.auderis.corusco.core.lifecycle.Subscription;
import cz.auderis.corusco.core.meta.OptionDescriptor;
import cz.auderis.corusco.core.resource.Resources;
import cz.auderis.corusco.core.value.ReadableValue;
import cz.auderis.corusco.swing.behavior.BehaviorScope;
import cz.auderis.corusco.swing.binding.Binding;
import cz.auderis.corusco.swing.binding.BindingFactory;
import cz.auderis.corusco.swing.binding.BindingScope;
import cz.auderis.corusco.swing.binding.SwingEdt;
import cz.auderis.corusco.swing.command.CommandResources;
import cz.auderis.corusco.swing.command.SwingActionAdapter;
import cz.auderis.corusco.swing.dialog.CancelConfirmation;
import cz.auderis.corusco.swing.dialog.DirtyState;
import cz.auderis.corusco.swing.dialog.DirtyStates;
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
import java.awt.GraphicsEnvironment;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.AbstractAction;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JColorChooser;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JRadioButton;
import javax.swing.JRootPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

/**
 * Provides the Corusco-backed application preferences dialog.
 */
@Slf4j
public final class PreferencesDialog {

    private static final String DIALOG_TITLE = "Application Configuration";
    private static final Resources RESOURCES = Resources.of(Map.ofEntries(
            resource(ApplicationIdentityPreferencesEditResources.APPLICATION_NAME_LABEL, "Application name"),
            resource(ApplicationVisualPreferencesEditResources.TERMINAL_FONT_FAMILY_LABEL, "Font"),
            resource(ApplicationVisualPreferencesEditResources.TERMINAL_FONT_SIZE_LABEL, "Font size"),
            resource(ApplicationVisualPreferencesEditResources.CURSOR_STYLE_LABEL, "Cursor"),
            resource(ApplicationVisualPreferencesEditResources.FONT_RENDERING_MODE_LABEL, "Font rendering"),
            resource(ApplicationVisualPreferencesEditResources.SCROLLBACK_SIZE_LABEL, "Scrollback"),
            resource(ApplicationShellPreferencesEditResources.PASTE_POLICY_LABEL, "Paste policy"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_FONT_FAMILY_LABEL, "Title font"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_FONT_SIZE_LABEL, "Title font size"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_FOREGROUND_COLOR_LABEL, "Title foreground"),
            resource(ApplicationPresentationPreferencesEditResources.TITLE_BACKGROUND_COLOR_LABEL, "Title background"),
            resource(ApplicationPresentationPreferencesEditResources.SHOW_SPECIAL_KEYS_LABEL, "Show special keys"),
            resource(ApplicationMcpPreferencesEditResources.ENABLED_LABEL, "Enabled"),
            resource(ApplicationMcpPreferencesEditResources.BIND_ADDRESS_LABEL, "Bind address"),
            resource(ApplicationMcpPreferencesEditResources.PORT_LABEL, "Port"),
            resource(ApplicationMcpPreferencesEditResources.AUTHORIZATION_MODE_LABEL, "Authorization"),
            resource(ApplicationMcpPreferencesEditResources.ACCESS_TOKEN_LABEL, "Access token"),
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
        AtomicReference<Optional<ApplicationSettings>> result = new AtomicReference<>(Optional.empty());
        runOnEdt(() -> result.set(showOnEdt(owner, settings)));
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

    private Optional<ApplicationSettings> showOnEdt(Frame owner, ApplicationSettings settings) {
        SwingEdt.requireEdt();
        log.trace("Showing application preferences dialog");
        ApplicationSettings effective = settings == null ? ApplicationSettings.defaults() : settings;
        ApplicationPreferencesSession session = ApplicationPreferencesSession.from(effective);
        PreferencesView view = new PreferencesView(RESOURCES);

        BehaviorScope formScope = new BehaviorScope();
        ApplicationIdentityPreferencesEditBindings.install(view, session.identity(), formScope);
        ApplicationVisualPreferencesEditBindings.install(view, session.visual(), formScope);
        ApplicationShellPreferencesEditBindings.install(view, session.shell(), formScope);
        ApplicationPresentationPreferencesEditBindings.install(view, session.presentation(), formScope);
        ApplicationMcpPreferencesEditBindings.install(view, session.mcp(), formScope);

        FormDialog<ApplicationPreferencesSession, ApplicationSettings> controller = new FormDialog<>(
                session,
                view,
                session.dirtyState(),
                confirmDiscard(owner));
        FormDialogLifecycle lifecycle = FormDialogLifecycle.of(controller);
        lifecycle.addBinding(formScope);

        FormDialogShell<ApplicationPreferencesSession, ApplicationSettings> shell =
                FormDialogShell.create(owner, DIALOG_TITLE, controller);
        shell.dialog()
             .setMinimumSize(new Dimension(680, 500));
        shell.dialog()
             .setSize(new Dimension(760, 560));
        shell.dialog()
             .setLocationRelativeTo(owner);

        FormDialogValidationBinding validation =
                lifecycle.addBinding(FormDialogValidationBinding.install(controller, view.validationSummary(), view.problemFocusResolver()));
        view.installDialogBindings(shell, controller, validation, lifecycle);
        session.observeChanges(lifecycle, () -> {
            controller.refreshCommandState();
            validation.refresh();
        });

        DialogResult<ApplicationSettings> dialogResult = shell.showModal();
        lifecycle.close();
        Optional<ApplicationSettings> accepted = dialogResult.acceptedValue();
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
        return () -> JOptionPane.YES_OPTION == JOptionPane.showConfirmDialog(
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

    private static final class ApplicationPreferencesSession extends AbstractCompositeFormModel<ApplicationSettings> {

        private final ApplicationSettings original;
        private final ApplicationIdentityPreferencesEditFormModel identity;
        private final ApplicationVisualPreferencesEditFormModel visual;
        private final ApplicationShellPreferencesEditFormModel shell;
        private final ApplicationPresentationPreferencesEditFormModel presentation;
        private final ApplicationMcpPreferencesEditFormModel mcp;

        private ApplicationPreferencesSession(
                ApplicationSettings original,
                ApplicationIdentityPreferencesEditFormModel identity,
                ApplicationVisualPreferencesEditFormModel visual,
                ApplicationShellPreferencesEditFormModel shell,
                ApplicationPresentationPreferencesEditFormModel presentation,
                ApplicationMcpPreferencesEditFormModel mcp
        ) {
            super(identity, visual, shell, presentation, mcp);
            this.original = original;
            this.identity = identity;
            this.visual = visual;
            this.shell = shell;
            this.presentation = presentation;
            this.mcp = mcp;
        }

        static ApplicationPreferencesSession from(ApplicationSettings settings) {
            TerminalPreferences terminal = settings.terminalPreferences();
            PresentationSettings presentationSettings = settings.presentationSettings();
            McpSettings mcpSettings = settings.mcpSettings();
            return new ApplicationPreferencesSession(
                    settings,
                    new ApplicationIdentityPreferencesEditFormModel(new ApplicationIdentityPreferencesEdit(settings.applicationName())),
                    new ApplicationVisualPreferencesEditFormModel(new ApplicationVisualPreferencesEdit(
                            terminal.fontFamily(),
                            terminal.fontSize(),
                            terminal.cursorStyle(),
                            terminal.fontRenderingMode(),
                            terminal.scrollbackSize())),
                    new ApplicationShellPreferencesEditFormModel(new ApplicationShellPreferencesEdit(terminal.pastePolicy())),
                    new ApplicationPresentationPreferencesEditFormModel(new ApplicationPresentationPreferencesEdit(
                            presentationSettings.titleFontFamily(),
                            presentationSettings.titleFontSize(),
                            nullToEmpty(presentationSettings.titleForegroundColor()),
                            nullToEmpty(presentationSettings.titleBackgroundColor()),
                            presentationSettings.showSpecialKeys())),
                    new ApplicationMcpPreferencesEditFormModel(new ApplicationMcpPreferencesEdit(
                            mcpSettings.enabled(),
                            mcpSettings.bindAddress(),
                            mcpSettings.port(),
                            mcpSettings.authorizationMode(),
                            mcpSettings.accessToken(),
                            mcpSettings.accessTokenHttpHeader())));
        }

        ApplicationIdentityPreferencesEditFormModel identity() {
            return identity;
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

        DirtyState dirtyState() {
            return DirtyStates.any(
                    () -> identity.applicationName.isDirty(),
                    () -> visual.terminalFontFamily.isDirty(),
                    () -> visual.terminalFontSize.isDirty(),
                    () -> visual.cursorStyle.isDirty(),
                    () -> visual.fontRenderingMode.isDirty(),
                    () -> visual.scrollbackSize.isDirty(),
                    () -> shell.pastePolicy.isDirty(),
                    () -> presentation.titleFontFamily.isDirty(),
                    () -> presentation.titleFontSize.isDirty(),
                    () -> presentation.titleForegroundColor.isDirty(),
                    () -> presentation.titleBackgroundColor.isDirty(),
                    () -> presentation.showSpecialKeys.isDirty(),
                    () -> mcp.enabled.isDirty(),
                    () -> mcp.bindAddress.isDirty(),
                    () -> mcp.port.isDirty(),
                    () -> mcp.authorizationMode.isDirty(),
                    () -> mcp.accessToken.isDirty(),
                    () -> mcp.accessTokenHttpHeader.isDirty());
        }

        void observeChanges(FormDialogLifecycle lifecycle, Runnable refresh) {
            BindingScope scope = new BindingScope();
            observe(scope, identity.applicationName.rawText(), refresh);
            observe(scope, visual.terminalFontFamily.rawText(), refresh);
            observe(scope, visual.terminalFontSize.rawText(), refresh);
            observe(scope, visual.cursorStyle.value(), refresh);
            observe(scope, visual.fontRenderingMode.value(), refresh);
            observe(scope, visual.scrollbackSize.rawText(), refresh);
            observe(scope, shell.pastePolicy.value(), refresh);
            observe(scope, presentation.titleFontFamily.rawText(), refresh);
            observe(scope, presentation.titleFontSize.rawText(), refresh);
            observe(scope, presentation.titleForegroundColor.rawText(), refresh);
            observe(scope, presentation.titleBackgroundColor.rawText(), refresh);
            observe(scope, presentation.showSpecialKeys.value(), refresh);
            observe(scope, mcp.enabled.value(), refresh);
            observe(scope, mcp.bindAddress.rawText(), refresh);
            observe(scope, mcp.port.rawText(), refresh);
            observe(scope, mcp.authorizationMode.value(), refresh);
            observe(scope, mcp.accessToken.rawText(), refresh);
            observe(scope, mcp.accessTokenHttpHeader.rawText(), refresh);
            lifecycle.addBinding(scope);
        }

        @Override
        protected ApplicationSettings createResult() {
            ApplicationIdentityPreferencesEdit identityResult = identity.toResult();
            ApplicationVisualPreferencesEdit visualResult = visual.toResult();
            ApplicationShellPreferencesEdit shellResult = shell.toResult();
            ApplicationPresentationPreferencesEdit presentationResult = presentation.toResult();
            ApplicationMcpPreferencesEdit mcpResult = mcp.toResult();
            TerminalPreferences currentTerminal = original.terminalPreferences();
            TerminalPreferences terminalPreferences = new TerminalPreferences(
                    trim(visualResult.terminalFontFamily()),
                    visualResult.terminalFontSize(),
                    currentTerminal.theme(),
                    visualResult.cursorStyle(),
                    visualResult.fontRenderingMode(),
                    visualResult.scrollbackSize(),
                    shellResult.pastePolicy(),
                    currentTerminal.borderColor(),
                    currentTerminal.borderSize(),
                    currentTerminal.tintColor(),
                    currentTerminal.tintStrength(),
                    currentTerminal.parserPluginId());
            PresentationSettings presentationSettings = new PresentationSettings(
                    trim(presentationResult.titleFontFamily()),
                    presentationResult.titleFontSize(),
                    blankToNull(presentationResult.titleForegroundColor()),
                    blankToNull(presentationResult.titleBackgroundColor()),
                    presentationResult.showSpecialKeys());
            McpSettings mcpSettings = new McpSettings(
                    mcpResult.enabled(),
                    trim(mcpResult.bindAddress()),
                    mcpResult.port(),
                    mcpResult.authorizationMode(),
                    mcpResult.accessToken(),
                    trim(mcpResult.accessTokenHttpHeader()));
            return new ApplicationSettings(
                    trim(identityResult.applicationName()),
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
                    .withUiLayoutSettings(original.uiLayoutSettings());
        }

        private static <T> void observe(BindingScope scope, ReadableValue<T> value, Runnable refresh) {
            Subscription subscription = value.subscribe(event -> refresh.run());
            scope.add(subscription::close);
        }

    }

    private static final class PreferencesView extends JPanel
            implements ApplicationIdentityPreferencesEditView,
            ApplicationVisualPreferencesEditView,
            ApplicationShellPreferencesEditView,
            ApplicationPresentationPreferencesEditView,
            ApplicationMcpPreferencesEditView {

        private static final long serialVersionUID = 1L;
        private static final KeyStroke ESCAPE = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
        private static final String ESCAPE_ACTION_KEY = "audatty.preferences.cancel";

        private final transient Resources resources;
        private final JTabbedPane tabs = new JTabbedPane();
        private final JLabel validationSummary = new JLabel();
        private final JTextField applicationName = new JTextField(18);
        private final JTextField terminalFontFamily = new JTextField(18);
        private final JTextField terminalFontSize = new JTextField(6);
        private final JComponent cursorStyle = radioPanel(ApplicationVisualPreferencesEditOptions.CURSOR_STYLE_DESCRIPTORS);
        private final JComponent fontRenderingMode = radioPanel(ApplicationVisualPreferencesEditOptions.FONT_RENDERING_MODE_DESCRIPTORS);
        private final JTextField scrollbackSize = new JTextField(8);
        private final JComponent pastePolicy = radioPanel(ApplicationShellPreferencesEditOptions.PASTE_POLICY_DESCRIPTORS);
        private final JTextField titleFontFamily = new JTextField(18);
        private final JTextField titleFontSize = new JTextField(6);
        private final JTextField titleForegroundColor = new JTextField(8);
        private final JTextField titleBackgroundColor = new JTextField(8);
        private final JCheckBox showSpecialKeys = new JCheckBox();
        private final JCheckBox mcpEnabled = new JCheckBox();
        private final JTextField mcpBindAddress = new JTextField(16);
        private final JTextField mcpPort = new JTextField(6);
        private final JComponent mcpAuthorizationMode = radioPanel(ApplicationMcpPreferencesEditOptions.AUTHORIZATION_MODE_DESCRIPTORS);
        private final JPasswordField mcpAccessToken = new JPasswordField(24);
        private final JTextField mcpAccessTokenHttpHeader = new JTextField(24);
        private final JButton saveButton = new JButton(resolve(FormDialog.OK_TEXT));
        private final JButton cancelButton = new JButton(resolve(FormDialog.CANCEL_TEXT));

        PreferencesView(Resources resources) {
            super(new BorderLayout(8, 8));
            this.resources = resources;
            applicationName.setEditable(false);
            terminalFontFamily.setEditable(false);
            titleFontFamily.setEditable(false);
            tabs.addTab("Application", identityPanel());
            tabs.addTab("Visual", visualPanel());
            tabs.addTab("Shell integration", shellPanel());
            tabs.addTab("Presentation", presentationPanel());
            tabs.addTab("AI integration", mcpPanel());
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
                FormDialogLifecycle lifecycle
        ) {
            lifecycle.addBinding(BindingFactory.enabled(saveButton, controller.okCommand().enabled()));
            lifecycle.addBinding(BindingFactory.enabled(cancelButton, controller.cancelCommand().enabled()));
            addButtonAction(lifecycle, saveButton, event -> {
                if (!shell.accept()) {
                    validation.refresh();
                    validation.focusFirstProblem();
                }
            });
            addButtonAction(lifecycle, cancelButton, event -> shell.cancel());
            lifecycle.addBinding(escapeBinding(shell.dialog().getRootPane(), shell));
            lifecycle.addBinding(defaultButtonBinding(shell.dialog().getRootPane(), saveButton));
        }

        ProblemFocusResolver problemFocusResolver() {
            Map<FieldKey<?, ?>, JComponent> targets = new LinkedHashMap<>();
            targets.put(ApplicationIdentityPreferencesEditFields.APPLICATION_NAME.asFieldKey(), applicationName);
            targets.put(ApplicationVisualPreferencesEditFields.TERMINAL_FONT_FAMILY.asFieldKey(), terminalFontFamily);
            targets.put(ApplicationVisualPreferencesEditFields.TERMINAL_FONT_SIZE.asFieldKey(), terminalFontSize);
            targets.put(ApplicationVisualPreferencesEditFields.CURSOR_STYLE, cursorStyle);
            targets.put(ApplicationVisualPreferencesEditFields.FONT_RENDERING_MODE, fontRenderingMode);
            targets.put(ApplicationVisualPreferencesEditFields.SCROLLBACK_SIZE.asFieldKey(), scrollbackSize);
            targets.put(ApplicationShellPreferencesEditFields.PASTE_POLICY, pastePolicy);
            targets.put(ApplicationPresentationPreferencesEditFields.TITLE_FONT_FAMILY.asFieldKey(), titleFontFamily);
            targets.put(ApplicationPresentationPreferencesEditFields.TITLE_FONT_SIZE.asFieldKey(), titleFontSize);
            targets.put(ApplicationPresentationPreferencesEditFields.TITLE_FOREGROUND_COLOR.asFieldKey(), titleForegroundColor);
            targets.put(ApplicationPresentationPreferencesEditFields.TITLE_BACKGROUND_COLOR.asFieldKey(), titleBackgroundColor);
            targets.put(ApplicationPresentationPreferencesEditFields.SHOW_SPECIAL_KEYS, showSpecialKeys);
            targets.put(ApplicationMcpPreferencesEditFields.ENABLED, mcpEnabled);
            targets.put(ApplicationMcpPreferencesEditFields.BIND_ADDRESS.asFieldKey(), mcpBindAddress);
            targets.put(ApplicationMcpPreferencesEditFields.PORT.asFieldKey(), mcpPort);
            targets.put(ApplicationMcpPreferencesEditFields.AUTHORIZATION_MODE, mcpAuthorizationMode);
            targets.put(ApplicationMcpPreferencesEditFields.ACCESS_TOKEN.asFieldKey(), mcpAccessToken);
            targets.put(ApplicationMcpPreferencesEditFields.ACCESS_TOKEN_HTTP_HEADER.asFieldKey(), mcpAccessTokenHttpHeader);
            return ProblemFocusResolver.fieldTargets(targets);
        }

        @Override
        public JTextField applicationNameField() {
            return applicationName;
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
        public JTextField accessTokenField() {
            return mcpAccessToken;
        }

        @Override
        public JTextField accessTokenHttpHeaderField() {
            return mcpAccessTokenHttpHeader;
        }

        private JPanel identityPanel() {
            JPanel panel = sectionPanel();
            addRow(panel, ApplicationIdentityPreferencesEditResources.APPLICATION_NAME_LABEL, applicationName);
            return panel;
        }

        private JPanel visualPanel() {
            JPanel panel = sectionPanel();
            addRow(panel, ApplicationVisualPreferencesEditResources.TERMINAL_FONT_FAMILY_LABEL,
                    fontFieldPanel(terminalFontFamily, ApplicationPreferencesActionsActions.chooseTerminalFontCommand(actions())));
            addRow(panel, ApplicationVisualPreferencesEditResources.TERMINAL_FONT_SIZE_LABEL, terminalFontSize);
            addRow(panel, ApplicationVisualPreferencesEditResources.CURSOR_STYLE_LABEL, cursorStyle);
            addRow(panel, ApplicationVisualPreferencesEditResources.FONT_RENDERING_MODE_LABEL, fontRenderingMode);
            addRow(panel, ApplicationVisualPreferencesEditResources.SCROLLBACK_SIZE_LABEL, scrollbackSize);
            return panel;
        }

        private JPanel shellPanel() {
            JPanel panel = sectionPanel();
            addRow(panel, ApplicationShellPreferencesEditResources.PASTE_POLICY_LABEL, pastePolicy);
            return panel;
        }

        private JPanel presentationPanel() {
            JPanel panel = sectionPanel();
            addRow(panel, ApplicationPresentationPreferencesEditResources.TITLE_FONT_FAMILY_LABEL,
                    fontFieldPanel(titleFontFamily, ApplicationPreferencesActionsActions.chooseTitleFontCommand(actions())));
            addRow(panel, ApplicationPresentationPreferencesEditResources.TITLE_FONT_SIZE_LABEL, titleFontSize);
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
            addRow(panel, ApplicationMcpPreferencesEditResources.ACCESS_TOKEN_LABEL, mcpAccessToken);
            addRow(panel, ApplicationMcpPreferencesEditResources.ACCESS_TOKEN_HTTP_HEADER_LABEL, mcpAccessTokenHttpHeader);
            panel.add(new JLabel("Restart"));
            panel.add(new JLabel("Changes take effect after application restart."), "growx");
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
            return new JPanel(GuiLayouts.settingsForm());
        }

        private void addRow(JPanel panel, ResourceKey<String> labelKey, JComponent component) {
            panel.add(new JLabel(resources.require(labelKey)));
            panel.add(component, "growx, wrap");
        }

        private JPanel fontFieldPanel(JTextField field, cz.auderis.corusco.core.command.Command command) {
            JPanel panel = new JPanel(GuiLayouts.inlineField());
            panel.add(field, "growx");
            panel.add(new JButton(new SwingActionAdapter(command, COMMAND_RESOURCES)));
            return panel;
        }

        private JPanel colorFieldPanel(JTextField field, cz.auderis.corusco.core.command.Command command) {
            JPanel panel = new JPanel(GuiLayouts.inlineField());
            panel.add(field, "growx");
            panel.add(new JButton(new SwingActionAdapter(command, COMMAND_RESOURCES)));
            return panel;
        }

        private ApplicationPreferencesActions actions() {
            return new ApplicationPreferencesActions(
                    () -> chooseFont(terminalFontFamily),
                    () -> chooseFont(titleFontFamily),
                    () -> chooseColor(titleForegroundColor),
                    () -> chooseColor(titleBackgroundColor));
        }

        private static JComponent radioPanel(List<? extends OptionDescriptor<?>> options) {
            JPanel panel = new JPanel(new MigLayout("insets 0, flowx", "", ""));
            ButtonGroup group = new ButtonGroup();
            for (OptionDescriptor<?> option : options) {
                JRadioButton button = new JRadioButton(humanize(option.value()));
                button.setActionCommand(option.key().id());
                group.add(button);
                panel.add(button);
            }
            return panel;
        }

        private static String humanize(Object value) {
            if (value instanceof Enum<?> enumValue) {
                return Arrays.stream(enumValue.name().toLowerCase(java.util.Locale.ROOT).split("_"))
                        .map(PreferencesView::capitalize)
                        .reduce((left, right) -> left + " " + right)
                        .orElse(enumValue.name());
            }
            return String.valueOf(value);
        }

        private static String capitalize(String value) {
            return value.isEmpty()
                    ? value
                    : Character.toUpperCase(value.charAt(0)) + value.substring(1);
        }

        private static void chooseFont(JTextField target) {
            JComboBox<String> fonts = new JComboBox<>(GraphicsEnvironment.getLocalGraphicsEnvironment()
                    .getAvailableFontFamilyNames());
            String currentFont = target.getText();
            fonts.setSelectedItem(currentFont.isBlank() ? Font.MONOSPACED : currentFont);
            int result = JOptionPane.showConfirmDialog(
                    target,
                    fonts,
                    "Choose Font",
                    JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE);
            if (result == JOptionPane.OK_OPTION) {
                target.setText(String.valueOf(fonts.getSelectedItem()));
            }
        }

        private static void chooseColor(JTextField target) {
            Color current = parseColor(target.getText()).orElse(Color.WHITE);
            Color selected = JColorChooser.showDialog(target, "Choose Color", current);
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
