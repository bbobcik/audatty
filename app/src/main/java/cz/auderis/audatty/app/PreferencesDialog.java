package cz.auderis.audatty.app;

import cz.auderis.audatty.app.config.ConfigurationEditorContext;
import cz.auderis.audatty.app.config.ConfigurationPanelAssembler;
import cz.auderis.audatty.app.config.AppConfigurationTabModule;
import cz.auderis.audatty.app.config.ConfigurationTabModel;
import cz.auderis.audatty.app.config.ConfigurationTarget;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ConfigurationEditCapability;
import cz.auderis.audatty.settings.ConfigurationScope;
import cz.auderis.audatty.settings.CursorStyle;
import cz.auderis.audatty.settings.FontRenderingMode;
import cz.auderis.audatty.settings.McpAuthorizationMode;
import cz.auderis.audatty.settings.McpSettings;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.settings.PresentationSettings;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.TerminalThemeName;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;

import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JColorChooser;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JRadioButton;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.Color;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Provides preferences dialog behavior for desktop application code.
 */

@Slf4j
public final class PreferencesDialog {

    private static final String APPLICATION_NAME = "Audatty";

    private final ConfigurationPanelAssembler configurationPanelAssembler;
    private final JTextField fontFamily = new JTextField(18);
    private final JSpinner fontSize = new JSpinner(new SpinnerNumberModel(14, 6, 72, 1));
    private final Map<CursorStyle, JRadioButton> cursorStyle = radioButtons(CursorStyle.values());
    private final Map<FontRenderingMode, JRadioButton> fontRenderingMode = radioButtons(FontRenderingMode.values());
    private final JSpinner scrollbackSize = new JSpinner(new SpinnerNumberModel(1_000, 0, 1_000_000, 100));
    private final Map<PastePolicy, JRadioButton> pastePolicy = radioButtons(PastePolicy.values());
    private final JTextField presentationTitleFontFamily = new JTextField(18);
    private final JSpinner presentationTitleFontSize = new JSpinner(new SpinnerNumberModel(28, 6, 96, 1));
    private final JTextField presentationTitleForegroundColor = new JTextField(8);
    private final JTextField presentationTitleBackgroundColor = new JTextField(8);
    private final JCheckBox presentationShowSpecialKeys = new JCheckBox();
    private final JCheckBox mcpEnabled = new JCheckBox();
    private final JTextField mcpBindAddress = new JTextField(16);
    private final JSpinner mcpPort = new JSpinner(new SpinnerNumberModel(McpSettings.DEFAULT_PORT, 1, 65_535, 1));
    private final Map<McpAuthorizationMode, JRadioButton> mcpAuthorizationMode = radioButtons(McpAuthorizationMode.values());
    private final JPasswordField mcpAccessToken = new JPasswordField(24);
    private final JTextField mcpAccessTokenHttpHeader = new JTextField(24);

    public PreferencesDialog() {
        this(new ConfigurationPanelAssembler(AppConfigurationTabModule.standardContributions()));
    }

    public PreferencesDialog(ConfigurationPanelAssembler configurationPanelAssembler) {
        this.configurationPanelAssembler = configurationPanelAssembler;
    }

    /**
     * Coordinates the radio buttons helper behavior for the surrounding workflow.
     */
    private static <E extends Enum<E>> Map<E, JRadioButton> radioButtons(E[] values) {
        Map<E, JRadioButton> result = new EnumMap<>(values[0].getDeclaringClass());
        ButtonGroup group = new ButtonGroup();
        for (E value : values) {
            JRadioButton button = new JRadioButton(value.name());
            group.add(button);
            result.put(value, button);
        }
        return result;
    }

    /**
     * Coordinates the monospaced font families helper behavior for the surrounding workflow.
     */
    private static String[] monospacedFontFamilies() {
        String[] families = GraphicsEnvironment.getLocalGraphicsEnvironment()
                                               .getAvailableFontFamilyNames();
        String[] monospaced = Arrays.stream(families)
                                    .filter(PreferencesDialog::isLikelyMonospaced)
                                    .sorted(String.CASE_INSENSITIVE_ORDER)
                                    .toArray(String[]::new);
        return monospaced.length == 0 ? new String[] { Font.MONOSPACED } : monospaced;
    }

    /**
     * Returns whether is likely monospaced is true for the current state.
     */
    private static boolean isLikelyMonospaced(String family) {
        String lower = family.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("mono")
                || lower.contains("consol")
                || lower.contains("courier")
                || lower.contains("code")
                || lower.contains("terminal")
                || lower.contains("dialoginput");
    }

    /**
     * Handles the show operation.
     */
    public Optional<ApplicationSettings> show(Frame owner, ApplicationSettings settings) {
        log.trace("Showing application preferences dialog");
        ApplicationSettings effective = settings == null ? ApplicationSettings.defaults() : settings;
        apply(effective);

        JTabbedPane contentPanel = contentPanel();
        while (true) {
            int result = JOptionPane.showOptionDialog(
                    owner,
                    contentPanel,
                    "Application Configuration",
                    JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE,
                    null,
                    new Object[] { "Save", "Cancel" },
                    "Save");
            if (result != 0) {
                log.debug("Application preferences dialog cancelled");
                return Optional.empty();
            }
            try {
                ApplicationSettings updated = toApplicationSettings(effective);
                log.info("Application preferences accepted mcpEnabled={} presentationSpecialKeys={} fontFamily={} fontSize={}",
                        updated.mcpSettings()
                               .enabled(),
                        updated.presentationSettings()
                               .showSpecialKeys(),
                        updated.terminalPreferences()
                               .fontFamily(),
                        updated.terminalPreferences()
                               .fontSize());
                return Optional.of(updated);
            } catch (RuntimeException exception) {
                log.warn("Application preferences validation failed", exception);
                final String errorMessage = exception.getMessage();
                JOptionPane.showMessageDialog(owner, errorMessage, "Validation Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    /**
     * Applies the apply operation to the current state.
     */
    private void apply(ApplicationSettings settings) {
        TerminalPreferences preferences = settings.terminalPreferences();
        McpSettings mcpSettings = settings.mcpSettings();
        PresentationSettings presentationSettings = settings.presentationSettings();
        fontFamily.setText(preferences.fontFamily());
        fontSize.setValue(preferences.fontSize());
        selectRadio(cursorStyle, preferences.cursorStyle());
        selectRadio(fontRenderingMode, preferences.fontRenderingMode());
        scrollbackSize.setValue(preferences.scrollbackSize());
        selectRadio(pastePolicy, preferences.pastePolicy());
        presentationTitleFontFamily.setText(presentationSettings.titleFontFamily());
        presentationTitleFontSize.setValue(presentationSettings.titleFontSize());
        presentationTitleForegroundColor.setText(nullToEmpty(presentationSettings.titleForegroundColor()));
        presentationTitleBackgroundColor.setText(nullToEmpty(presentationSettings.titleBackgroundColor()));
        presentationShowSpecialKeys.setSelected(presentationSettings.showSpecialKeys());
        mcpEnabled.setSelected(mcpSettings.enabled());
        mcpBindAddress.setText(mcpSettings.bindAddress());
        mcpPort.setValue(mcpSettings.port());
        selectRadio(mcpAuthorizationMode, mcpSettings.authorizationMode());
        mcpAccessToken.setText(mcpSettings.accessToken());
        mcpAccessTokenHttpHeader.setText(mcpSettings.accessTokenHttpHeader());
    }

    /**
     * Coordinates the content panel helper behavior for the surrounding workflow.
     */
    JTabbedPane contentPanel() {
        ConfigurationTarget target = new ConfigurationTarget(
                ConfigurationScope.APPLICATION,
                "",
                "application",
                APPLICATION_NAME,
                Set.of(ConfigurationEditCapability.APPLICATION_SETTINGS));
        ConfigurationEditorContext context = new ConfigurationEditorContext(null, target, new ApplicationPreferencesTabModel());
        return configurationPanelAssembler.assemble(context);
    }

    /**
     * Converts the current state into the to application settings representation.
     */
    private ApplicationSettings toApplicationSettings(ApplicationSettings current) {
        TerminalPreferences currentPreferences = current.terminalPreferences();
        TerminalPreferences preferences = new TerminalPreferences(
                fontFamily.getText()
                          .trim(),
                ((Number) fontSize.getValue()).intValue(),
                TerminalThemeName.DARK,
                selectedRadio(cursorStyle),
                selectedRadio(fontRenderingMode),
                ((Number) scrollbackSize.getValue()).intValue(),
                selectedRadio(pastePolicy),
                currentPreferences.borderColor(),
                currentPreferences.borderSize(),
                currentPreferences.tintColor(),
                currentPreferences.tintStrength(),
                currentPreferences.parserPluginId());
        PresentationSettings presentationSettings = new PresentationSettings(
                presentationTitleFontFamily.getText()
                                           .trim(),
                ((Number) presentationTitleFontSize.getValue()).intValue(),
                blankToNull(presentationTitleForegroundColor.getText()),
                blankToNull(presentationTitleBackgroundColor.getText()),
                presentationShowSpecialKeys.isSelected());
        McpSettings mcpSettings = new McpSettings(
                mcpEnabled.isSelected(),
                mcpBindAddress.getText()
                              .trim(),
                ((Number) mcpPort.getValue()).intValue(),
                selectedRadio(mcpAuthorizationMode),
                String.valueOf(mcpAccessToken.getPassword()),
                mcpAccessTokenHttpHeader.getText()
                                        .trim());
        return new ApplicationSettings(
                APPLICATION_NAME,
                current.lastHost(),
                current.lastPort(),
                current.lastUsername(),
                current.lastPrivateKeyFile(),
                preferences.scrollbackSize(),
                preferences,
                current.configurationTree(),
                mcpSettings,
                current.inputSequences(),
                presentationSettings,
                current.sensitiveTextEntries())
                .withUiLayoutSettings(current.uiLayoutSettings());
    }

    private static <E extends Enum<E>> void selectRadio(Map<E, JRadioButton> buttons, E value) {
        buttons.get(value)
               .setSelected(true);
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    /**
     * Coordinates the selected radio helper behavior for the surrounding workflow.
     */
    private static <E extends Enum<E>> E selectedRadio(Map<E, JRadioButton> buttons) {
        return buttons.entrySet()
                      .stream()
                      .filter(entry -> entry.getValue()
                                            .isSelected())
                      .map(Map.Entry::getKey)
                      .findFirst()
                      .orElseThrow();
    }

    private static String blankToNull(String text) {
        String value = text == null ? "" : text.trim();
        return value.isEmpty() ? null : value;
    }

    /**
     * Coordinates the main panel helper behavior for the surrounding workflow.
     */
    private JPanel mainPanel() {
        JPanel panel = sectionPanel();
        panel.add(new JLabel("Application name"));
        panel.add(new JLabel(APPLICATION_NAME), "growx, wrap");
        return panel;
    }

    private JPanel sectionPanel() {
        return new JPanel(new MigLayout("insets 16 18 16 18, fillx", "[right]16[grow,fill]", ""));
    }

    /**
     * Coordinates the visual panel helper behavior for the surrounding workflow.
     */
    private JPanel visualPanel() {
        JPanel panel = sectionPanel();
        panel.add(new JLabel("Font"));
        panel.add(fontSelectionPanel(), "growx, wrap");
        panel.add(new JLabel("Font size"));
        panel.add(fontSize, "growx, wrap");
        panel.add(new JLabel("Cursor"));
        panel.add(radioPanel(cursorStyle), "growx, wrap");
        panel.add(new JLabel("Font rendering"));
        panel.add(radioPanel(fontRenderingMode), "growx, wrap");
        panel.add(new JLabel("Scrollback"));
        panel.add(scrollbackSize, "growx, wrap");
        return panel;
    }

    private JPanel fontSelectionPanel() {
        return fontTextFieldPanel(fontFamily);
    }

    private static <E extends Enum<E>> JPanel radioPanel(Map<E, JRadioButton> buttons) {
        JPanel panel = new JPanel(new MigLayout("insets 0, flowx", "", ""));
        buttons.values()
               .forEach(panel::add);
        return panel;
    }

    /**
     * Coordinates the font text field panel helper behavior for the surrounding workflow.
     */
    private JPanel fontTextFieldPanel(JTextField field) {
        field.setEditable(false);
        JPanel panel = new JPanel(new MigLayout("insets 0, fillx", "[grow][]", ""));
        JButton chooseButton = new JButton("Choose");
        chooseButton.addActionListener(event -> chooseFont(field));
        panel.add(field, "growx");
        panel.add(chooseButton);
        return panel;
    }

    /**
     * Lets the user choose the choose font value.
     */
    private void chooseFont(JTextField target) {
        final String[] fontFamilyNames = GraphicsEnvironment.getLocalGraphicsEnvironment()
                                                            .getAvailableFontFamilyNames();
        JComboBox<String> fonts = new JComboBox<>(fontFamilyNames);
        final String targetText = target.getText();
        fonts.setSelectedItem(targetText.isBlank() ? Font.MONOSPACED : targetText);
        int result = JOptionPane.showConfirmDialog(null, fonts, "Choose Font", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result == JOptionPane.OK_OPTION) {
            target.setText(String.valueOf(fonts.getSelectedItem()));
            log.debug("Application font selected fontFamily={}", target.getText());
        }
    }

    /**
     * Coordinates the shell integration panel helper behavior for the surrounding workflow.
     */
    private JPanel shellIntegrationPanel() {
        JPanel panel = sectionPanel();
        panel.add(new JLabel("Paste policy"));
        panel.add(radioPanel(pastePolicy), "growx, wrap");
        return panel;
    }

    /**
     * Coordinates the presentation panel helper behavior for the surrounding workflow.
     */
    private JPanel presentationPanel() {
        JPanel panel = sectionPanel();
        panel.add(new JLabel("Title font"));
        panel.add(fontTextFieldPanel(presentationTitleFontFamily), "growx, wrap");
        panel.add(new JLabel("Title font size"));
        panel.add(presentationTitleFontSize, "growx, wrap");
        panel.add(new JLabel("Title foreground"));
        panel.add(colorFieldPanel(presentationTitleForegroundColor), "growx, wrap");
        panel.add(new JLabel("Title background"));
        panel.add(colorFieldPanel(presentationTitleBackgroundColor), "growx, wrap");
        panel.add(new JLabel("Show special keys"));
        panel.add(presentationShowSpecialKeys, "growx, wrap");
        return panel;
    }

    /**
     * Coordinates the color field panel helper behavior for the surrounding workflow.
     */
    private JPanel colorFieldPanel(JTextField field) {
        JPanel panel = new JPanel(new MigLayout("insets 0, fillx", "[grow][]", ""));
        JButton chooseButton = new JButton("Choose");
        chooseButton.addActionListener(event -> {
            final String colorText = field.getText();
            Color current = parseColor(colorText).orElse(Color.WHITE);
            Color selected = JColorChooser.showDialog(panel, "Choose Color", current);
            if (selected != null) {
                final String selectedColor = String.format("#%02X%02X%02X", selected.getRed(), selected.getGreen(), selected.getBlue());
                field.setText(selectedColor);
            }
        });
        panel.add(field, "growx");
        panel.add(chooseButton);
        return panel;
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
     * Coordinates the mcp panel helper behavior for the surrounding workflow.
     */
    private JPanel mcpPanel() {
        JPanel panel = sectionPanel();
        panel.add(new JLabel("Enabled"));
        panel.add(mcpEnabled, "growx, wrap");
        panel.add(new JLabel("Bind address"));
        panel.add(mcpBindAddress, "growx, wrap");
        panel.add(new JLabel("Port"));
        panel.add(mcpPort, "growx, wrap");
        panel.add(new JLabel("Authorization"));
        panel.add(radioPanel(mcpAuthorizationMode), "growx, wrap");
        panel.add(new JLabel("Access token"));
        panel.add(mcpAccessToken, "growx, wrap");
        panel.add(new JLabel("Token HTTP header"));
        panel.add(mcpAccessTokenHttpHeader, "growx, wrap");
        panel.add(new JLabel("Restart"));
        panel.add(new JLabel("Changes take effect after application restart."), "growx");
        return panel;
    }

    private final class ApplicationPreferencesTabModel implements ConfigurationTabModel {
        @Override
        public javax.swing.JComponent createTabContent(String tabId, ConfigurationEditorContext context) {
            return switch (tabId) {
                case "application.main" -> mainPanel();
                case "application.visual" -> visualPanel();
                case "application.shell" -> shellIntegrationPanel();
                case "application.presentation" -> presentationPanel();
                case "application.mcp" -> mcpPanel();
                default -> throw new IllegalArgumentException("Unsupported application configuration tab id: " + tabId);
            };
        }
    }
}
