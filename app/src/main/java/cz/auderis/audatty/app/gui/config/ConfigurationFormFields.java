package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.app.gui.SettingsLabels;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Component;
import java.util.function.Supplier;

/** Swing field construction and validation shared by configuration tabs. */
final class ConfigurationFormFields {
    private ConfigurationFormFields() {
    }

    static JPanel editorPanel(String columns) {
        var panel = new JPanel(GuiLayouts.settingsForm(columns));
        panel.setOpaque(false);
        return panel;
    }

    static int spinnerValue(JSpinner spinner, String recovery) {
        var field = ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField();
        if (field.isEditValid()) {
            try {
                return ((Number) field.getFormatter().stringToValue(field.getText())).intValue();
            } catch (java.text.ParseException ignored) {
                // Keep the invalid text available for correction.
            }
        }
        throw new IllegalArgumentException(recovery);
    }

    static <T> JComboBox<T> inheritedCombo(T[] values, T selected, T inherited) {
        var comboBox = new JComboBox<>(values);
        comboBox.setRenderer(choiceRenderer("Inherited (" + SettingsLabels.choice(inherited) + ")"));
        comboBox.setSelectedItem(selected);
        return comboBox;
    }

    static DefaultListCellRenderer choiceRenderer(String emptyLabel) {
        return new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean cellHasFocus) {
                putClientProperty("html.disable", true);
                return super.getListCellRendererComponent(list, value == null ? emptyLabel : SettingsLabels.choice(value),
                        index, selected, cellHasFocus);
            }
        };
    }

    @SuppressWarnings("unchecked")
    static <T> T selectedNullable(JComboBox<T> comboBox) {
        return (T) comboBox.getSelectedItem();
    }

    static void addInheritedRow(JPanel panel, String label, JComponent component, String tooltip, Runnable clearAction) {
        addInheritedRow(panel, label, component, component, tooltip, clearAction);
    }

    static void addInheritedRow(JPanel panel, String label, JComponent component, JComponent input, String tooltip, Runnable clearAction) {
        JButton inheritButton = new JButton("Use inherited");
        inheritButton.setToolTipText("Use inherited value · " + tooltip);
        inheritButton.getAccessibleContext().setAccessibleName("Use inherited " + label);
        inheritButton.addActionListener(event -> clearAction.run());
        switch (input) {
            case JTextField field -> {
                Runnable refresh = () -> inheritButton.setEnabled(!field.getText().isBlank());
                field.getDocument().addDocumentListener((SimpleDocumentListener) refresh::run);
                refresh.run();
            }
            case JComboBox<?> box -> {
                box.addActionListener(event -> inheritButton.setEnabled(box.getSelectedItem() != null));
                inheritButton.setEnabled(box.getSelectedItem() != null);
            }
            default -> throw new IllegalArgumentException("Unsupported inherited field " + input.getClass().getSimpleName());
        }
        var caption = new JLabel(label);
        caption.setLabelFor(input);
        GuiLayouts.followVisibility(component, caption, inheritButton);
        panel.add(caption);
        String width = component instanceof JTextField text && text.getColumns() <= 8 ? ", wmax 112" : "";
        panel.add(component, "left, growx, wmin 0" + width);
        panel.add(inheritButton, "wrap");
    }

    static void watchProblem(JTextField field, Supplier<?> parse) {
        Runnable refresh = () -> {
            String problem = null;
            try {
                parse.get();
            } catch (IllegalArgumentException invalid) {
                problem = invalid.getMessage();
            }
            field.putClientProperty("JComponent.outline", problem == null ? null : "error");
            field.setToolTipText(problem);
            field.getAccessibleContext().setAccessibleDescription(problem);
        };
        field.getDocument().addDocumentListener((SimpleDocumentListener) refresh::run);
        refresh.run();
    }

    @FunctionalInterface
    interface SimpleDocumentListener extends DocumentListener {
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
}
