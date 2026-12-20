package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.dialog.FontChoice;
import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;
import cz.auderis.audatty.app.gui.dialog.FontChooserDialog;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.app.gui.SettingsLabels;
import cz.auderis.audatty.settings.CursorStyle;
import cz.auderis.audatty.settings.FontRenderingMode;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.TerminalPreferences;
import cz.auderis.audatty.settings.TerminalThemeName;
import cz.auderis.audatty.settings.TerminalVisualPreferences;
import cz.auderis.audatty.terminal.swing.TerminalTheme;
import lombok.extern.slf4j.Slf4j;
import net.miginfocom.swing.MigLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.List;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import cz.auderis.audatty.app.gui.config.ConfigurationFormFields.SimpleDocumentListener;

import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.addInheritedRow;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.editorPanel;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.inheritedCombo;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.selectedNullable;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.watchProblem;

/** Owns the terminal appearance editor, its live preview, and its draft binding. */
@Slf4j
final class TerminalVisualConfigurationTab {
    private TerminalVisualConfigurationTab() {
    }

    static void register(SwitchingConfigurationTabModel model, String tabId, boolean editable, String owner,
                                        JFrame frame, Supplier<InheritableTerminalPreferences> current,
                                        Supplier<TerminalPreferences> ancestor, MainWindowConfigurationController controller) {
        if (!editable) {
            model.registerReadOnlyTab(tabId, ignored -> {
                JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS);
                panel.add(new JLabel("Visual settings are unavailable because this target cannot be uniquely addressed."), "span");
                return panel;
            });
            return;
        }
        model.registerTab(tabId, ignored -> {
            var controls = visualControls(frame, owner, current, ancestor.get(), false);
            var context = controller.displayAppearanceContext(frame);
            var button = context == null ? null : new DisplayAppearanceButton(
                    new DisplayAppearanceDraft(controller.displayAppearanceProfiles()),
                    () -> context.apply(controls.read().get().applyTo(current.get())));
            JComponent[] fields = controls.fields();
            if (button != null) {
                controls.scope().add(button, java.awt.BorderLayout.EAST);
                fields = Arrays.copyOf(fields, fields.length + 1);
                fields[fields.length - 1] = button;
            }
            model.registerDraft(tabId, () -> {
                var visual = controls.read().get();
                return draft -> {
                    var edited = draft.editTerminal(visual::applyTo);
                    return button == null ? edited : edited.editDisplayAppearances(button.profiles());
                };
            }, () -> {
                controls.reload().run();
                if (button != null) button.reset(controller.displayAppearanceProfiles());
            }, fields);
            return controls.panel();
        });
    }

    record VisualControls(JPanel panel, JPanel scope, Supplier<TerminalVisualPreferences> read, Runnable reload, JComponent[] fields) {}

    static VisualControls visualControls(
            Component frame,
            String owner,
            Supplier<InheritableTerminalPreferences> current,
            TerminalPreferences ancestor,
            boolean snapshot
    ) {
        InheritableTerminalPreferences preferences = current.get();
        var fontField = new JTextField(18);
        var fontFaceField = new JTextField();
        fontField.setEditable(false);
        fontField.putClientProperty("JTextField.placeholderText", "Inherited (" + ancestor.fontFamily() + ")");
        JTextField fontSizeField = new JTextField(preferences.fontSize() == null ? "" : preferences.fontSize()
                                                                                                   .toString(), 8);
        fontSizeField.putClientProperty("JTextField.placeholderText", "Inherited: " + ancestor.fontSize());
        Supplier<FontChoice> currentFont = () -> {
            String family = blankToNull(fontField.getText());
            String face = InheritableTerminalPreferences.resolveFontFace(
                    family, blankToNull(fontFaceField.getText()), ancestor.fontFace());
            Integer size = optionalIntegerOrNull(fontSizeField.getText());
            return new FontChoice(Objects.requireNonNullElse(family, ancestor.fontFamily()), face,
                    size != null && size > 0 ? size : ancestor.fontSize());
        };
        var fontRow = new JPanel(GuiLayouts.inlineField());
        var chooseFont = new JButton("Choose Font…");
        chooseFont.addActionListener(event -> {
            FontChoice selected = FontChooserDialog.choose(chooseFont, currentFont.get(), Font.PLAIN, 1, 999);
            if (selected != null) {
                fontField.setText(selected.family());
                fontFaceField.setText(nullToEmpty(selected.face()));
                fontSizeField.setText(Integer.toString(selected.size()));
            }
        });
        fontRow.add(fontField, "growx, wmin 0");
        fontRow.add(chooseFont);
        JComboBox<TerminalThemeName> themeBox = inheritedCombo(TerminalThemeName.values(), preferences.theme(), ancestor.theme());
        JComboBox<CursorStyle> cursorBox = inheritedCombo(CursorStyle.values(), preferences.cursorStyle(), ancestor.cursorStyle());
        JComboBox<FontRenderingMode> fontRenderingBox = inheritedCombo(
                FontRenderingMode.values(), preferences.fontRenderingMode(), ancestor.fontRenderingMode());
        JTextField borderColorField = new JTextField(nullToEmpty(preferences.borderColor()), 8);
        JTextField borderSizeField = new JTextField(preferences.borderSize() == null ? "" : preferences.borderSize()
                                                                                                       .toString(), 8);
        borderSizeField.putClientProperty("JTextField.placeholderText", ancestor.borderSize() == null
                ? "None" : "Inherited: " + ancestor.borderSize());
        JTextField tintColorField = new JTextField(nullToEmpty(preferences.tintColor()), 8);
        JTextField tintStrengthField = new JTextField(preferences.tintStrength() == null ? "" : preferences.tintStrength()
                                                                                                           .toString(), 8);
        var fontSize = appearanceNumber(fontSizeField, 1, Integer.MAX_VALUE, "Font size must be a positive whole number.");
        var borderSize = appearanceNumber(borderSizeField, 0, Integer.MAX_VALUE, "Border size must be zero or a positive whole number.");
        var tintStrength = appearanceNumber(tintStrengthField, 0, 100, "Tint strength must be a whole number from 0 to 100.");
        JSlider tintStrengthSlider = new JSlider(0, 100, preferences.tintStrength() == null ? 0 : preferences.tintStrength());
        tintStrengthSlider.setMajorTickSpacing(50);
        tintStrengthSlider.setPaintTicks(true);
        tintStrengthSlider.setPaintLabels(true);
        TerminalVisualPreview visualPreview = new TerminalVisualPreview(snapshot ? TerminalPreferences.defaults() : ancestor,
                () -> selectedNullable(themeBox), () -> selectedNullable(fontRenderingBox),
                borderColorField::getText, borderSizeField::getText, tintColorField::getText, tintStrengthField::getText);
        tintStrengthSlider.addChangeListener(event -> {
            int value = tintStrengthSlider.getValue();
            if (!Integer.valueOf(value).equals(optionalIntegerOrNull(tintStrengthField.getText()))) {
                tintStrengthField.setText(Integer.toString(value));
            }
        });
        List<JTextField> previewFields = List.of(borderColorField, borderSizeField, tintColorField, tintStrengthField);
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

        JPanel panel = editorPanel(GuiLayouts.FORM_COLUMNS_WITH_TRAILING_ACTION);
        var scope = new JPanel(new java.awt.BorderLayout(8, 0));
        scope.setOpaque(false);
        var status = new JLabel(owner);
        status.setToolTipText(owner);
        scope.add(status, java.awt.BorderLayout.CENTER);
        if (!owner.isBlank()) panel.add(scope, "span, growx, wmin 0, wrap");
        JLabel effectiveFont = new JLabel();
        var fontGuidance = new JTextArea();
        fontGuidance.setEditable(false);
        fontGuidance.setOpaque(false);
        fontGuidance.setLineWrap(true);
        fontGuidance.setWrapStyleWord(true);
        fontGuidance.setFont(effectiveFont.getFont());
        Runnable updateEffectiveFont = () -> {
            FontChoice choice = currentFont.get();
            var resolved = FixedWidthFonts.resolve(choice);
            Font font = resolved.font();
            FontChoice displayed = resolved.guidance() == null ? choice
                    : new FontChoice(font.getFamily(Locale.ROOT), font.getFontName(Locale.ROOT), choice.size());
            effectiveFont.setText(displayed.family() + " · " + displayed.variantLabel() + " · " + displayed.size() + " pt");
            fontGuidance.setText(resolved.guidance());
            fontGuidance.setVisible(resolved.guidance() != null);
            visualPreview.setFont(font);
            visualPreview.repaint();
        };
        SimpleDocumentListener fontChanged = () -> SwingUtilities.invokeLater(updateEffectiveFont);
        fontField.getDocument().addDocumentListener(fontChanged);
        fontFaceField.getDocument().addDocumentListener(fontChanged);
        fontSizeField.getDocument().addDocumentListener(fontChanged);
        addVisualRow(snapshot, panel, "Font family", fontRow, fontField, "Inherited value: " + ancestor.fontFamily(), () -> {
            fontField.setText("");
            fontFaceField.setText("");
        });
        addVisualRow(snapshot, panel, "Font size", fontSizeField, fontSizeField, "Ancestor value: " + ancestor.fontSize(), () -> fontSizeField.setText(""));
        addVisualRow(snapshot, panel, "Theme", themeBox, themeBox, "Inherited value: " + SettingsLabels.choice(ancestor.theme()), () -> themeBox.setSelectedItem(null));
        addVisualRow(snapshot, panel, "Cursor", cursorBox, cursorBox, "Inherited value: " + SettingsLabels.choice(ancestor.cursorStyle()), () -> cursorBox.setSelectedItem(null));
        addVisualRow(snapshot, panel, "Font rendering", fontRenderingBox, fontRenderingBox, "Inherited value: " + SettingsLabels.choice(ancestor.fontRenderingMode()), () -> fontRenderingBox.setSelectedItem(null));
        var frameHeading = new JLabel("Border and tint");
        frameHeading.setFont(frameHeading.getFont().deriveFont(Font.BOLD));
        panel.add(frameHeading, "span, gaptop 4, wrap");
        addVisualRow(snapshot, panel, "Border color", colorFieldPanel(frame, borderColorField), borderColorField,
                "Inherited value: " + colorLabel(ancestor.borderColor()), () -> borderColorField.setText(""));
        addVisualRow(snapshot, panel, "Border size", borderSizeField, borderSizeField, "Ancestor value: " + valueLabel(ancestor.borderSize()), () -> borderSizeField.setText(""));
        addVisualRow(snapshot, panel, "Tint color", colorFieldPanel(frame, tintColorField), tintColorField,
                "Inherited value: " + colorLabel(ancestor.tintColor()), () -> tintColorField.setText(""));
        addVisualRow(snapshot, panel, "Tint strength", tintStrengthPanel(tintStrengthField, tintStrengthSlider), tintStrengthField,
                "Inherited value: " + valueLabel(ancestor.tintStrength()), () -> {
            tintStrengthSlider.setValue(0);
            tintStrengthField.setText("");
        });
        var previewHeading = new JLabel("Preview");
        previewHeading.setFont(frameHeading.getFont());
        panel.add(previewHeading, "gaptop 4");
        var fontLabel = new JLabel("Effective font");
        fontLabel.setLabelFor(effectiveFont);
        panel.add(fontLabel, "span 2, split 2, left, gapright 8, gaptop 4");
        panel.add(effectiveFont, "growx, wmin 0, gaptop 4, wrap");
        panel.add(fontGuidance, "span, growx, wmin 0, hidemode 3, wrap");
        panel.add(visualPreview, "span, growx, h 88!, wrap");
        Runnable reload = () -> {
            InheritableTerminalPreferences saved = current.get();
            fontField.setText(nullToEmpty(saved.fontFamily()));
            fontFaceField.setText(nullToEmpty(saved.fontFace()));
            fontSizeField.setText(Objects.toString(saved.fontSize(), ""));
            themeBox.setSelectedItem(saved.theme());
            cursorBox.setSelectedItem(saved.cursorStyle());
            fontRenderingBox.setSelectedItem(saved.fontRenderingMode());
            borderColorField.setText(nullToEmpty(saved.borderColor()));
            borderSizeField.setText(Objects.toString(saved.borderSize(), ""));
            tintColorField.setText(nullToEmpty(saved.tintColor()));
            tintStrengthSlider.setValue(saved.tintStrength() == null ? 0 : saved.tintStrength());
            tintStrengthField.setText(Objects.toString(saved.tintStrength(), ""));
            updateEffectiveFont.run();
            status.setText(owner);
        };
        reload.run();
        Supplier<TerminalVisualPreferences> read = () -> new TerminalVisualPreferences(blankToNull(fontField.getText()), fontSize.get(),
                selectedNullable(themeBox), selectedNullable(cursorBox), selectedNullable(fontRenderingBox),
                blankToNull(borderColorField.getText()), borderSize.get(),
                blankToNull(tintColorField.getText()), tintStrength.get(), blankToNull(fontFaceField.getText()));
        return new VisualControls(panel, scope, read, reload, new JComponent[]{fontField, fontFaceField, fontSizeField, themeBox,
                cursorBox, fontRenderingBox, borderColorField, borderSizeField, tintColorField, tintStrengthField});
    }

    private static void addVisualRow(boolean snapshot, JPanel panel, String label, JComponent component, JComponent input,
                                     String inherited, Runnable restore) {
        if (snapshot) {
            var caption = new JLabel(label);
            caption.setLabelFor(input);
            panel.add(caption);
            panel.add(component, "growx, wmin 0, span 2, wrap");
        } else {
            addInheritedRow(panel, label, component, input, inherited, restore);
        }
    }

    private static JPanel colorFieldPanel(Component frame, JTextField field) {
        JPanel panel = new JPanel(GuiLayouts.inlineField());
        JButton chooseButton = new JButton("Choose");
        chooseButton.addActionListener(event -> {
            Color initial = parseColor(field.getText()).orElse(Color.BLACK);
            Color selected = ResizableOptionPane.chooseColor(frame, "Terminal Color", initial);
            if (selected != null) {
                field.setText(toHex(selected));
                log.debug("Color selected value={}", field.getText());
            }
        });
        panel.add(field, "growx");
        panel.add(chooseButton);
        return panel;
    }

    private static JPanel tintStrengthPanel(JTextField field, JSlider slider) {
        JPanel panel = new JPanel(new MigLayout("insets 0, fillx", "[][grow]", ""));
        panel.setOpaque(false);
        slider.setOpaque(false);
        field.setColumns(4);
        panel.add(field, "");
        panel.add(slider, "growx");
        return panel;
    }

    private static Integer optionalInteger(String text) {
        String value = text == null ? "" : text.trim();
        return value.isEmpty() ? null : Integer.parseInt(value);
    }

    private static Supplier<Integer> appearanceNumber(JTextField field, int minimum, int maximum, String recovery) {
        Supplier<Integer> parse = () -> {
            if (field.getText().isBlank()) return null;
            Integer number = optionalIntegerOrNull(field.getText());
            if (number == null || number < minimum || number > maximum) {
                throw new IllegalArgumentException(recovery);
            }
            return number;
        };
        watchProblem(field, parse);
        return parse;
    }

    private static Integer optionalIntegerOrNull(String text) {
        try {
            return optionalInteger(text);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static String blankToNull(String text) {
        String value = text == null ? "" : text.trim();
        return value.isEmpty() ? null : value;
    }

    private static String nullToEmpty(String text) {
        return text == null ? "" : text;
    }

    private static Optional<Color> parseColor(String text) {
        if (text == null || text.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(Color.decode(text));
    }

    private static String toHex(Color color) {
        return String.format("#%02X%02X%02X", color.getRed(), color.getGreen(), color.getBlue());
    }

    private static String colorLabel(String color) {
        return color == null ? "none" : color;
    }

    private static String valueLabel(Integer value) {
        return value == null ? "none" : value.toString();
    }

    static final class TerminalVisualPreview extends JComponent {
        private static final long serialVersionUID = 1L;
        private final transient TerminalPreferences ancestor;
        private final transient java.util.function.Supplier<TerminalThemeName> themeBox;
        private final transient java.util.function.Supplier<FontRenderingMode> fontRenderingBox;
        private final transient java.util.function.Supplier<String> borderColorField;
        private final transient java.util.function.Supplier<String> borderSizeField;
        private final transient java.util.function.Supplier<String> tintColorField;
        private final transient java.util.function.Supplier<String> tintStrengthField;
        private final Color[] sampleColors = { Color.WHITE, Color.BLACK, new Color(25, 80, 180), new Color(180, 40, 40), new Color(40, 140, 80), new Color(230, 190, 50), new Color(130, 80, 170), new Color(50, 160, 170), new Color(130, 130, 130) };

        TerminalVisualPreview(
                TerminalPreferences ancestor,
                java.util.function.Supplier<TerminalThemeName> themeBox,
                java.util.function.Supplier<FontRenderingMode> fontRenderingBox,
                java.util.function.Supplier<String> borderColorField,
                java.util.function.Supplier<String> borderSizeField,
                java.util.function.Supplier<String> tintColorField,
                java.util.function.Supplier<String> tintStrengthField
        ) {
            this.ancestor = ancestor;
            this.themeBox = themeBox;
            this.fontRenderingBox = fontRenderingBox;
            this.borderColorField = borderColorField;
            this.borderSizeField = borderSizeField;
            this.tintColorField = tintColorField;
            this.tintStrengthField = tintStrengthField;
            setPreferredSize(new Dimension(240, 96));
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D graphics2d = (Graphics2D) graphics.create();
            try {
                TerminalThemeName themeName = themeBox.get();
                if (themeName == null) {
                    themeName = ancestor.theme();
                }
                TerminalTheme theme = themeName == TerminalThemeName.LIGHT ? TerminalTheme.light() : TerminalTheme.dark();
                FontRenderingMode fontRenderingMode = fontRenderingBox.get();
                if (fontRenderingMode == null) {
                    fontRenderingMode = ancestor.fontRenderingMode();
                }
                Font font = getFont();
                Color borderColor = parseColor(borderColorField.get()).or(() -> parseColor(ancestor.borderColor()))
                                                                          .orElse(null);
                int borderSize = Optional.ofNullable(optionalIntegerOrNull(borderSizeField.get()))
                                         .orElse(Optional.ofNullable(ancestor.borderSize())
                                                         .orElse(0));
                if (borderColor == null) {
                    borderSize = 0;
                }
                Color tint = parseColor(tintColorField.get()).or(() -> parseColor(ancestor.tintColor()))
                                                                 .orElse(null);
                int strength = Optional.ofNullable(optionalIntegerOrNull(tintStrengthField.get()))
                                       .orElse(Optional.ofNullable(ancestor.tintStrength())
                                                       .orElse(0));
                final int clampedStrength = Math.clamp(strength, 0, 100);
                final long roundedAlpha = Math.round(90.0 * clampedStrength / 100.0);
                int alpha = Math.clamp((int) roundedAlpha, 0, 90);

                graphics2d.setColor(theme.background());
                graphics2d.fillRect(0, 0, getWidth(), getHeight());
                if (borderSize > 0) {
                    graphics2d.setColor(borderColor);
                    graphics2d.fillRect(0, 0, getWidth(), borderSize);
                    final int bottomBorderY = Math.max(0, getHeight() - borderSize);
                    graphics2d.fillRect(0, bottomBorderY, getWidth(), borderSize);
                    graphics2d.fillRect(0, 0, borderSize, getHeight());
                    final int rightBorderX = Math.max(0, getWidth() - borderSize);
                    graphics2d.fillRect(rightBorderX, 0, borderSize, getHeight());
                }

                int innerX = borderSize + 6;
                int innerY = borderSize + 6;
                final int preferredInnerWidth = getWidth() - borderSize * 2 - 12;
                int innerWidth = Math.max(1, preferredInnerWidth);
                final int preferredInnerHeight = getHeight() - borderSize * 2 - 12;
                int innerHeight = Math.max(1, preferredInnerHeight);
                int gap = 3;
                final int minimumGridWidth = Math.max(42, innerWidth / 3);
                int gridWidth = Math.min(78, minimumGridWidth);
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
                        final int tintRed = tint.getRed();
                        final int tintGreen = tint.getGreen();
                        final int tintBlue = tint.getBlue();
                        final Color tintedCellColor = new Color(tintRed, tintGreen, tintBlue, alpha);
                        graphics2d.setColor(tintedCellColor);
                        graphics2d.fillRect(x, y, cellWidth, cellHeight);
                    }
                    graphics2d.setColor(new Color(80, 80, 80));
                    graphics2d.drawRect(x, y, cellWidth, cellHeight);
                }

                int textX = innerX + gridWidth + 12;
                applyFontRendering(graphics2d, fontRenderingMode);
                int lineHeight = innerHeight / 3;
                int size = Math.clamp(font.getSize(), 9, 22);
                graphics2d.setFont(font.deriveFont((float) size));
                while (size > 9 && graphics2d.getFontMetrics().getHeight() > lineHeight) {
                    graphics2d.setFont(font.deriveFont((float) --size));
                }
                var metrics = graphics2d.getFontMetrics();
                int baseline = innerY + (lineHeight - metrics.getHeight()) / 2 + metrics.getAscent();
                graphics2d.setColor(theme.foreground());
                graphics2d.drawString("user@prod:~$ tail -f app.log", textX, baseline);
                graphics2d.drawString("WARN deploy window active", textX, baseline + lineHeight);
                graphics2d.drawString("OK   service healthy", textX, baseline + 2 * lineHeight);
                if (tint != null && alpha > 0) {
                    final int tintRed = tint.getRed();
                    final int tintGreen = tint.getGreen();
                    final int tintBlue = tint.getBlue();
                    final Color overlayColor = new Color(tintRed, tintGreen, tintBlue, alpha);
                    graphics2d.setColor(overlayColor);
                    final int overlayWidth = Math.max(0, getWidth() - borderSize * 2);
                    final int overlayHeight = Math.max(0, getHeight() - borderSize * 2);
                    graphics2d.fillRect(borderSize, borderSize, overlayWidth, overlayHeight);
                }
            } finally {
                graphics2d.dispose();
            }
        }

        private void applyFontRendering(Graphics2D graphics, FontRenderingMode fontRenderingMode) {
            switch (fontRenderingMode) {
                case NORMAL -> graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
                case ANTIALIAS -> graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                case CLEAR_TYPE -> graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
            }
        }
    }
}
