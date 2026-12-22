package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.HelpSurfaces;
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
import cz.auderis.corusco.core.key.FieldKey;
import cz.auderis.corusco.core.key.ResourceKey;
import cz.auderis.corusco.core.meta.OptionDescriptor;
import cz.auderis.corusco.core.resource.Resources;
import cz.auderis.corusco.swing.binding.Binding;
import cz.auderis.corusco.swing.binding.BindingFactory;
import cz.auderis.corusco.swing.command.SwingActionAdapter;
import cz.auderis.corusco.swing.dialog.FormDialog;
import cz.auderis.corusco.swing.dialog.FormDialogLifecycle;
import cz.auderis.corusco.swing.dialog.FormDialogShell;
import cz.auderis.corusco.swing.dialog.FormDialogValidationBinding;
import cz.auderis.corusco.swing.dialog.ProblemFocusResolver;
import net.miginfocom.swing.MigLayout;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Font;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyEvent;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.swing.AbstractAction;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JRootPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.JTextArea;
import javax.swing.UIManager;
import javax.swing.KeyStroke;

/** Swing fields and bindings for the application preferences transaction. */
final class ApplicationPreferencesView extends JPanel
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
    private final NotificationPreferencesPanel notifications = new NotificationPreferencesPanel();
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
    private final JButton saveButton;
    private final JButton cancelButton;
    private final JPanel appearance;

    ApplicationPreferencesView(Resources resources) {
        super(new BorderLayout());
        this.resources = resources;
        saveButton = new JButton(resources.resolve(FormDialog.OK_TEXT, FormDialog.OK_TEXT.id()));
        cancelButton = new JButton(resources.resolve(FormDialog.CANCEL_TEXT, FormDialog.CANCEL_TEXT.id()));
        terminalFontFamily.setEditable(false);
        terminalFontFace.setEditable(false);
        terminalFontFace.putClientProperty("JTextField.placeholderText", "Regular");
        titleFontFamily.setEditable(false);
        titleFontFace.setEditable(false);
        titleFontFace.putClientProperty("JTextField.placeholderText", "Bold");
        pastePolicy.setLayout(new MigLayout(GuiLayouts.STACKED_CHOICES));
        mcpAuthorizationMode.setLayout(new MigLayout(GuiLayouts.STACKED_CHOICES));
        fontRenderingMode.setLayout(new MigLayout(GuiLayouts.STACKED_CHOICES));
        appearance = visualPanel();
        tabs.addPage("Appearance", HelpSurfaces.page(appearance, "settings.appearance"), true);
        tabs.addPage("Terminal", HelpSurfaces.page(shellPanel(), "settings.terminal"), true);
        tabs.addPage("Notifications", HelpSurfaces.page(notifications, "settings.notifications"), true);
        tabs.addPage("Workspace", HelpSurfaces.page(workspacePanel(), "settings.workspace"), true);
        tabs.addPage("System", HelpSurfaces.page(systemPanel(), "settings.system"), true);
        tabs.addPage("Presentation", HelpSurfaces.page(presentationPanel(), "settings.presentation"), true);
        tabs.addPage("AI Access", HelpSurfaces.page(mcpPanel(), "settings.ai-access"), true);
        add(tabs, BorderLayout.CENTER);
        add(buttonPanel(), BorderLayout.SOUTH);
    }

    void addSequenceEditor(ConfigurationEditorPanel.SequenceEditor catalog) {
        tabs.addPage("Input Sequences", HelpSurfaces.page(catalog.view(), "settings.sequences"), false);
    }

    void addSnippetVariables(javax.swing.JComponent variables) {
        tabs.addPage("Snippet Variables", HelpSurfaces.page(variables, "settings.variables"), false);
    }

    void addDisplayAppearance(DisplayAppearanceButton button) {
        appearance.add(button, "span, left, wrap");
    }

    JTabbedPane tabbedPane() {
        return tabs;
    }

    NotificationPreferencesPanel notifications() { return notifications; }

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
        targets.put(NotificationPreferencesEditFields.SILENCE_SECONDS.asFieldKey(), notifications.silenceSecondsField());
        targets.put(NotificationPreferencesEditFields.ACKNOWLEDGEMENT_SECONDS.asFieldKey(), notifications.acknowledgementSecondsField());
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
        var preview = new TerminalVisualConfigurationTab.TerminalVisualPreview(
                cz.auderis.audatty.settings.TerminalPreferences.defaults(),
                () -> selectedOption(theme, ApplicationVisualPreferencesEditOptions.THEME_DESCRIPTORS),
                () -> selectedOption(fontRenderingMode, ApplicationVisualPreferencesEditOptions.FONT_RENDERING_MODE_DESCRIPTORS),
                () -> "", () -> "", () -> "", () -> "");
        for (var group : List.of(theme, fontRenderingMode)) {
            for (var item : group.getComponents()) ((JRadioButton) item).addItemListener(event -> preview.repaint());
        }
        Runnable refresh = () -> {
            int size = 14;
            try {
                size = Math.clamp(Integer.parseInt(terminalFontSize.getText()), 1, 100);
            } catch (NumberFormatException ignored) {
                // Incomplete edits are validated by the form binding.
            }
            preview.setFont(new Font(terminalFontFamily.getText(), Font.PLAIN, size));
        };
        for (var field : List.of(terminalFontFamily, terminalFontSize)) {
            field.getDocument().addDocumentListener((ConfigurationFormFields.SimpleDocumentListener) refresh::run);
        }
        refresh.run();
        panel.add(new JLabel("Preview"), "top");
        panel.add(preview, "growx, wrap");
        return panel;
    }

    private static <T> T selectedOption(JComponent group, List<? extends OptionDescriptor<T>> options) {
        for (int i = 0; i < options.size(); i++) {
            if (((JRadioButton) group.getComponent(i)).isSelected()) return options.get(i).value();
        }
        return null;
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
        wakePolicy.setLayout(new MigLayout(GuiLayouts.STACKED_CHOICES));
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
        installSwatch(color);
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
        panel.add(new JLabel("Changes take effect after restart."), "span, wrap");
        panel.add(new JLabel("Manage tokens in Tools > AI Access Status."), "span, wrap");
        return panel;
    }

    private JPanel buttonPanel() {
        JPanel panel = new JPanel(new MigLayout(GuiLayouts.ACTION_ROW, "[grow][][pref!][pref!]", "[]"));
        validationSummary.setForeground(cz.auderis.audatty.app.gui.GuiPalette.FAILURE.on(validationSummary));
        panel.add(validationSummary, "growx");
        panel.add(new JLabel(), "growx");
        panel.add(saveButton);
        panel.add(cancelButton);
        return panel;
    }

    private JPanel sectionPanel() {
        var panel = new JPanel(GuiLayouts.settingsForm());
        panel.setOpaque(false);
        return panel;
    }

    private void addRow(JPanel panel, ResourceKey<String> labelKey, JComponent component) {
        var label = new JLabel(resources.require(labelKey));
        if (component instanceof JCheckBox check) {
            check.setText(label.getText());
            panel.add(check, "span, left, wrap");
            return;
        }
        var target = component instanceof JPanel nested ? nested.getComponent(0) : component;
        label.setLabelFor(target);
        if (component instanceof JPanel nested && target instanceof JTextField) {
            for (var child : nested.getComponents()) {
                if (child instanceof JButton button) {
                    button.getAccessibleContext().setAccessibleName("Choose " + label.getText());
                }
            }
        }
        GuiLayouts.followVisibility(component, label);
        panel.add(label, component instanceof JPanel && target instanceof JRadioButton ? "top, gaptop 3" : "");
        String width = component instanceof JTextField text && text.getColumns() <= 8 ? ", wmax 104" : "";
        panel.add(component, "growx, left, wmin 0" + width + ", wrap");
    }

    private JPanel fontFieldPanel(JTextField field, cz.auderis.corusco.core.command.Command command) {
        JPanel panel = new JPanel(GuiLayouts.inlineField());
        panel.setOpaque(false);
        panel.add(field, "growx");
        panel.add(new JButton(new SwingActionAdapter(command, key -> resources.resolve(key, key.id()))));
        return panel;
    }

    private static void installSwatch(JTextField field) {
        field.putClientProperty("JTextField.placeholderText", "Default");
        Runnable update = () -> {
            String value = field.getText().strip();
            var swatch = new JLabel();
            swatch.setOpaque(true);
            swatch.setPreferredSize(new java.awt.Dimension(14, 14));
            if (value.matches("#[a-fA-F0-9]{6}")) {
                swatch.setBackground(Color.decode(value));
                swatch.setBorder(javax.swing.BorderFactory.createLineBorder(java.awt.Color.GRAY));
                field.putClientProperty("JTextField.leadingComponent", swatch);
            } else field.putClientProperty("JTextField.leadingComponent", null);
        };
        field.getDocument().addDocumentListener((ConfigurationFormFields.SimpleDocumentListener) update::run);
        update.run();
    }

    private JPanel colorFieldPanel(JTextField field, cz.auderis.corusco.core.command.Command command) {
        installSwatch(field);
        return fontFieldPanel(field, command);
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

    void updateFontGuidance() {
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

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    private static String blankToNull(String text) {
        String value = text == null ? "" : text.trim();
        return value.isEmpty() ? null : value;
    }
}
