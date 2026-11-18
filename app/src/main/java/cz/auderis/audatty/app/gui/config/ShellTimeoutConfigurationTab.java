package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.settings.TerminalPreferences;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.Component;
import java.util.function.Supplier;

import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.choiceRenderer;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.editorPanel;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.spinnerValue;
import static cz.auderis.audatty.app.gui.config.ConfigurationFormFields.watchProblem;

/** Edits the inherited shell timeout settings for a saved target. */
final class ShellTimeoutConfigurationTab {
    private ShellTimeoutConfigurationTab() {
    }

    static JPanel build(Supplier<InheritableTerminalPreferences> current, TerminalPreferences ancestor,
                                    SwitchingConfigurationTabModel model, String tab) {
        var inherit = new JCheckBox("Use inherited settings");
        var source = new JComboBox<>(ShellTimeoutSettings.Source.values());
        source.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                          boolean selected, boolean focused) {
                return super.getListCellRendererComponent(list,
                        value == ShellTimeoutSettings.Source.FIXED ? "Fixed estimate" : "From shell", index, selected, focused);
            }
        });
        var fixed = timeoutSeconds();
        var warning = timeoutSeconds();
        var automatic = new JComboBox<>(ShellTimeoutSettings.Hold.values());
        automatic.setRenderer(choiceRenderer(""));
        var duration = timeoutSeconds();
        var action = new JTextField(18);
        var sound = new NotificationSoundControl(new cz.auderis.audatty.app.gui.session.TimeoutWarningSound(
                cz.auderis.audatty.app.ApplicationPaths.audattyHome())::play);
        var detached = new JCheckBox("Protect tmux while disconnected");
        detached.setToolTipText("Install the tmux Timeout Companion and attach with audatty_tmux.");
        var panel = editorPanel(GuiLayouts.FORM_COLUMNS_WITH_TRAILING_ACTION);
        panel.add(inherit, "span, wrap");
        addTimeoutField(panel, "Timeout source", source);
        addTimeoutField(panel, "Fixed timeout (seconds)", fixed);
        addTimeoutField(panel, "Warn before expiry (seconds)", warning);
        addTimeoutField(panel, "Automatic hold", automatic);
        addTimeoutField(panel, "Hold duration (seconds)", duration);
        addTimeoutField(panel, "Bash hold function", action);
        action.setToolTipText("Use default for the built-in hold, or enter the name of a reviewed Bash function.");
        addTimeoutField(panel, "Background warning sound", sound);
        panel.add(detached, "span, wrap");
        panel.add(new JLabel("Install the Shell Timeout snippet on the server after changing the hold duration or function."),
                "span, wmin 0, wrap");

        Runnable availability = () -> {
            boolean edit = !inherit.isSelected();
            source.setEnabled(edit);
            fixed.setEnabled(edit && source.getSelectedItem() == ShellTimeoutSettings.Source.FIXED);
            warning.setEnabled(edit);
            automatic.setEnabled(edit);
            duration.setEnabled(edit);
            action.setEnabled(edit);
            sound.enableChoice(edit);
            detached.setEnabled(edit);
        };
        var reload = (Runnable) () -> {
            var own = current.get().shellTimeout();
            var value = own == null ? ancestor.shellTimeout() : own;
            inherit.setSelected(own == null);
            source.setSelectedItem(value.source());
            fixed.setValue(value.fixedSeconds() > 0 ? value.fixedSeconds() : 300);
            warning.setValue(value.warningSeconds());
            automatic.setSelectedItem(value.hold());
            duration.setValue(value.holdSeconds());
            action.setText(value.action());
            sound.setCue(value.warningSound());
            detached.setSelected(value.protectDetachedTmux());
            availability.run();
        };
        inherit.addActionListener(event -> availability.run());
        source.addActionListener(event -> availability.run());
        reload.run();
        model.registerDraft(tab, () -> {
            ShellTimeoutSettings value = null;
            if (!inherit.isSelected()) {
                var mode = (ShellTimeoutSettings.Source) source.getSelectedItem();
                value = new ShellTimeoutSettings(mode,
                        mode == ShellTimeoutSettings.Source.FIXED ? timeoutValue(fixed) : 0, timeoutValue(warning),
                        (ShellTimeoutSettings.Hold) automatic.getSelectedItem(), timeoutValue(duration),
                        action.getText().strip(), sound.cue(), detached.isSelected());
            }
            var override = value;
            return draft -> draft.editTerminal(terminal -> terminal.withShellTimeout(override));
        }, reload, inherit, source, (JSpinner.DefaultEditor) fixed.getEditor(), (JSpinner.DefaultEditor) warning.getEditor(),
                automatic, (JSpinner.DefaultEditor) duration.getEditor(), action, sound.selection(), detached);
        return panel;
    }

    private static JSpinner timeoutSeconds() {
        var spinner = new JSpinner(new SpinnerNumberModel(1, 1, ShellTimeoutSettings.MAX_SECONDS, 1));
        var field = ((JSpinner.DefaultEditor) spinner.getEditor()).getTextField();
        watchProblem(field, () -> {
            try {
                return field.getFormatter().stringToValue(field.getText());
            } catch (java.text.ParseException invalid) {
                throw new IllegalArgumentException("Enter a duration from 1 to 86400 seconds.");
            }
        });
        return spinner;
    }

    private static int timeoutValue(JSpinner spinner) {
        return spinnerValue(spinner, "Enter a duration from 1 to 86400 seconds.");
    }

    private static void addTimeoutField(JPanel panel, String name, JComponent field) {
        var label = new JLabel(name);
        label.setLabelFor(field);
        panel.add(label);
        panel.add(field, field instanceof JSpinner ? "growx, wmax 112, left, wrap" : "growx, wrap");
    }
}
