package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.SessionAttentionSettings.Activity;
import cz.auderis.audatty.settings.SessionAttentionSettings.Trigger;
import cz.auderis.corusco.core.meta.OptionDescriptor;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.util.List;
import java.util.function.Function;

@SuppressWarnings("serial")
final class NotificationPreferencesPanel extends JPanel implements NotificationPreferencesEditView {
    private final JPanel trigger = choices(NotificationPreferencesEditOptions.TRIGGER_DESCRIPTORS, value -> switch (value) {
        case Trigger.EITHER -> "Either trigger";
        case Trigger.OSC -> "OSC notification";
        case Trigger.ACTIVITY -> "Output after silence";
    });
    private final JPanel activity = choices(NotificationPreferencesEditOptions.ACTIVITY_DESCRIPTORS, value -> switch (value) {
        case Activity.ANY_OUTPUT -> "Any terminal output";
        case Activity.CONTENT -> "Changed content";
        case Activity.NEW_LINES -> "New lines";
    });
    private final JTextField silenceSeconds = new JTextField(6);
    private final JTextField acknowledgementSeconds = new JTextField(6);
    private final JCheckBox flash = new JCheckBox("Flash taskbar");
    private final JCheckBox icon = new JCheckBox("Mark session in Connections");
    private final NotificationSoundControl sound = new NotificationSoundControl(
            new cz.auderis.audatty.app.gui.session.SessionAttentionSound()::play);

    NotificationPreferencesPanel() {
        super(cz.auderis.audatty.app.gui.GuiLayouts.settingsForm());
        setOpaque(false);
        row("Trigger", trigger);
        row("Terminal activity", activity);
        row("Silence before alert (seconds)", silenceSeconds);
        row("Badge duration (seconds)", acknowledgementSeconds);
        add(flash, "span, wrap");
        add(icon, "span, wrap");
        row("Notification sound", sound);
    }

    private void row(String title, JComponent control) {
        var label = new JLabel(title);
        label.setLabelFor(control);
        add(label);
        add(control, "wrap");
    }

    private static <T> JPanel choices(List<OptionDescriptor<T>> descriptors, Function<T, String> label) {
        var panel = new JPanel(new MigLayout("insets 0, wrap 1", "", "[]0[]0[]"));
        panel.setOpaque(false);
        var group = new ButtonGroup();
        for (var option : descriptors) {
            var button = new JRadioButton(label.apply(option.value()));
            button.setOpaque(false);
            button.setActionCommand(option.key().id());
            group.add(button);
            panel.add(button);
        }
        return panel;
    }

    @Override public JComponent triggerGroup() { return trigger; }
    @Override public JComponent activityGroup() { return activity; }
    @Override public JTextField silenceSecondsField() { return silenceSeconds; }
    @Override public JTextField acknowledgementSecondsField() { return acknowledgementSeconds; }
    @Override public JCheckBox flashBox() { return flash; }
    @Override public JCheckBox iconBox() { return icon; }
    @Override public JTextField soundSelectionField() { return sound.selection(); }
}
