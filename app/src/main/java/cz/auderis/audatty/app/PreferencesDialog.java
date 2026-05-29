package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.CursorStyle;
import cz.auderis.audatty.settings.FontRenderingMode;
import cz.auderis.audatty.settings.McpAuthorizationMode;
import cz.auderis.audatty.settings.McpSettings;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.TerminalThemeName;
import net.miginfocom.swing.MigLayout;

import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JSpinner;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.Optional;

public final class PreferencesDialog {

    private final JTextField applicationName = new JTextField(24);
    private final JComboBox<String> fontFamily = new JComboBox<>(monospacedFontFamilies());
    private final JSpinner fontSize = new JSpinner(new SpinnerNumberModel(14, 6, 72, 1));
    private final JComboBox<TerminalThemeName> theme = new JComboBox<>(TerminalThemeName.values());
    private final JComboBox<CursorStyle> cursorStyle = new JComboBox<>(CursorStyle.values());
    private final JComboBox<FontRenderingMode> fontRenderingMode = new JComboBox<>(FontRenderingMode.values());
    private final JSpinner scrollbackSize = new JSpinner(new SpinnerNumberModel(1_000, 0, 1_000_000, 100));
    private final JComboBox<PastePolicy> pastePolicy = new JComboBox<>(PastePolicy.values());
    private final JCheckBox mcpEnabled = new JCheckBox();
    private final JTextField mcpBindAddress = new JTextField(16);
    private final JSpinner mcpPort = new JSpinner(new SpinnerNumberModel(McpSettings.DEFAULT_PORT, 1, 65_535, 1));
    private final JComboBox<McpAuthorizationMode> mcpAuthorizationMode = new JComboBox<>(McpAuthorizationMode.values());
    private final JPasswordField mcpAccessToken = new JPasswordField(24);
    private final JTextField mcpAccessTokenHttpHeader = new JTextField(24);

    public Optional<ApplicationSettings> show(Frame owner, ApplicationSettings settings) {
        ApplicationSettings effective = settings == null ? ApplicationSettings.defaults() : settings;
        apply(effective);

        JTabbedPane contentPanel = contentPanel();
        while (true) {
            int result = JOptionPane.showConfirmDialog(
                    owner,
                    contentPanel,
                    "Application Configuration",
                    JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE);
            if (result != JOptionPane.OK_OPTION) {
                return Optional.empty();
            }
            try {
                return Optional.of(toApplicationSettings(effective));
            } catch (RuntimeException exception) {
                JOptionPane.showMessageDialog(owner, exception.getMessage(), "Validation Error", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void apply(ApplicationSettings settings) {
        TerminalPreferences preferences = settings.terminalPreferences();
        McpSettings mcpSettings = settings.mcpSettings();
        applicationName.setText(settings.applicationName());
        fontFamily.setSelectedItem(preferences.fontFamily());
        fontSize.setValue(preferences.fontSize());
        theme.setSelectedItem(preferences.theme());
        cursorStyle.setSelectedItem(preferences.cursorStyle());
        fontRenderingMode.setSelectedItem(preferences.fontRenderingMode());
        scrollbackSize.setValue(preferences.scrollbackSize());
        pastePolicy.setSelectedItem(preferences.pastePolicy());
        mcpEnabled.setSelected(mcpSettings.enabled());
        mcpBindAddress.setText(mcpSettings.bindAddress());
        mcpPort.setValue(mcpSettings.port());
        mcpAuthorizationMode.setSelectedItem(mcpSettings.authorizationMode());
        mcpAccessToken.setText(mcpSettings.accessToken());
        mcpAccessTokenHttpHeader.setText(mcpSettings.accessTokenHttpHeader());
    }

    private ApplicationSettings toApplicationSettings(ApplicationSettings current) {
        TerminalPreferences currentPreferences = current.terminalPreferences();
        TerminalPreferences preferences = new TerminalPreferences(
                String.valueOf(fontFamily.getSelectedItem()),
                ((Number) fontSize.getValue()).intValue(),
                (TerminalThemeName) theme.getSelectedItem(),
                (CursorStyle) cursorStyle.getSelectedItem(),
                (FontRenderingMode) fontRenderingMode.getSelectedItem(),
                ((Number) scrollbackSize.getValue()).intValue(),
                (PastePolicy) pastePolicy.getSelectedItem(),
                currentPreferences.borderColor(),
                currentPreferences.borderSize(),
                currentPreferences.tintColor(),
                currentPreferences.tintStrength(),
                currentPreferences.parserPluginId());
        McpSettings mcpSettings = new McpSettings(
                mcpEnabled.isSelected(),
                mcpBindAddress.getText().trim(),
                ((Number) mcpPort.getValue()).intValue(),
                (McpAuthorizationMode) mcpAuthorizationMode.getSelectedItem(),
                String.valueOf(mcpAccessToken.getPassword()),
                mcpAccessTokenHttpHeader.getText().trim());
        return new ApplicationSettings(
                applicationName.getText().trim(),
                current.lastHost(),
                current.lastPort(),
                current.lastUsername(),
                current.lastPrivateKeyFile(),
                preferences.scrollbackSize(),
                preferences,
                current.rootGroup(),
                mcpSettings,
                current.inputSequences());
    }

    private JTabbedPane contentPanel() {
        JTabbedPane tabs = new JTabbedPane();
        tabs.addTab("Main", mainPanel());
        tabs.addTab("Visual", visualPanel());
        tabs.addTab("MCP", mcpPanel());
        return tabs;
    }

    private JPanel mainPanel() {
        JPanel panel = sectionPanel();
        panel.add(new JLabel("Application name"));
        panel.add(applicationName, "growx, wrap");
        return panel;
    }

    private JPanel visualPanel() {
        JPanel panel = sectionPanel();
        panel.add(new JLabel("Font"));
        panel.add(fontFamily, "growx, wrap");
        panel.add(new JLabel("Font size"));
        panel.add(fontSize, "growx, wrap");
        panel.add(new JLabel("Theme"));
        panel.add(theme, "growx, wrap");
        panel.add(new JLabel("Cursor"));
        panel.add(cursorStyle, "growx, wrap");
        panel.add(new JLabel("Font rendering"));
        panel.add(fontRenderingMode, "growx, wrap");
        panel.add(new JLabel("Scrollback"));
        panel.add(scrollbackSize, "growx, wrap");
        panel.add(new JLabel("Paste"));
        panel.add(pastePolicy, "growx, wrap");
        return panel;
    }

    private JPanel mcpPanel() {
        JPanel panel = sectionPanel();
        panel.add(new JLabel("Enabled"));
        panel.add(mcpEnabled, "growx, wrap");
        panel.add(new JLabel("Bind address"));
        panel.add(mcpBindAddress, "growx, wrap");
        panel.add(new JLabel("Port"));
        panel.add(mcpPort, "growx, wrap");
        panel.add(new JLabel("Authorization"));
        panel.add(mcpAuthorizationMode, "growx, wrap");
        panel.add(new JLabel("Access token"));
        panel.add(mcpAccessToken, "growx, wrap");
        panel.add(new JLabel("Token HTTP header"));
        panel.add(mcpAccessTokenHttpHeader, "growx, wrap");
        panel.add(new JLabel("Restart"));
        panel.add(new JLabel("Changes take effect after application restart."), "growx");
        return panel;
    }

    private JPanel sectionPanel() {
        return new JPanel(new MigLayout("insets 12, fillx", "[][grow]", ""));
    }

    private static String[] monospacedFontFamilies() {
        String[] families = GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames();
        String[] monospaced = Arrays.stream(families)
                .filter(PreferencesDialog::isLikelyMonospaced)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toArray(String[]::new);
        return monospaced.length == 0 ? new String[] { Font.MONOSPACED } : monospaced;
    }

    private static boolean isLikelyMonospaced(String family) {
        String lower = family.toLowerCase(java.util.Locale.ROOT);
        return lower.contains("mono")
                || lower.contains("consol")
                || lower.contains("courier")
                || lower.contains("code")
                || lower.contains("terminal")
                || lower.contains("dialoginput");
    }
}
