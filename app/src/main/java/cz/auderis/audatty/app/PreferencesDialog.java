package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.CursorStyle;
import cz.auderis.audatty.settings.FontRenderingMode;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.TerminalThemeName;
import net.miginfocom.swing.MigLayout;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import java.awt.Font;
import java.awt.Frame;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.Optional;

public final class PreferencesDialog {

    private final JComboBox<String> fontFamily = new JComboBox<>(monospacedFontFamilies());
    private final JSpinner fontSize = new JSpinner(new SpinnerNumberModel(14, 6, 72, 1));
    private final JComboBox<TerminalThemeName> theme = new JComboBox<>(TerminalThemeName.values());
    private final JComboBox<CursorStyle> cursorStyle = new JComboBox<>(CursorStyle.values());
    private final JComboBox<FontRenderingMode> fontRenderingMode = new JComboBox<>(FontRenderingMode.values());
    private final JSpinner scrollbackSize = new JSpinner(new SpinnerNumberModel(1_000, 0, 1_000_000, 100));
    private final JComboBox<PastePolicy> pastePolicy = new JComboBox<>(PastePolicy.values());

    public Optional<TerminalPreferences> show(Frame owner, TerminalPreferences preferences) {
        TerminalPreferences effective = preferences == null ? TerminalPreferences.defaults() : preferences;
        fontFamily.setSelectedItem(effective.fontFamily());
        fontSize.setValue(effective.fontSize());
        theme.setSelectedItem(effective.theme());
        cursorStyle.setSelectedItem(effective.cursorStyle());
        fontRenderingMode.setSelectedItem(effective.fontRenderingMode());
        scrollbackSize.setValue(effective.scrollbackSize());
        pastePolicy.setSelectedItem(effective.pastePolicy());

        int result = JOptionPane.showConfirmDialog(owner, contentPanel(), "Preferences", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) {
            return Optional.empty();
        }
        return Optional.of(new TerminalPreferences(
                String.valueOf(fontFamily.getSelectedItem()),
                ((Number) fontSize.getValue()).intValue(),
                (TerminalThemeName) theme.getSelectedItem(),
                (CursorStyle) cursorStyle.getSelectedItem(),
                (FontRenderingMode) fontRenderingMode.getSelectedItem(),
                ((Number) scrollbackSize.getValue()).intValue(),
                (PastePolicy) pastePolicy.getSelectedItem(),
                effective.borderColor(),
                effective.borderSize(),
                effective.tintColor(),
                effective.tintStrength()));
    }

    private JPanel contentPanel() {
        JPanel panel = new JPanel(new MigLayout("fillx, insets 0", "[][grow]", ""));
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
