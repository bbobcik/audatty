package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.SessionAttentionSettings;
import cz.auderis.audatty.settings.SessionAttentionSettings.Activity;
import cz.auderis.audatty.settings.SessionAttentionSettings.Trigger;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.Component;
import java.util.Optional;

public final class SessionAttentionSettingsDialog {
    private SessionAttentionSettingsDialog() {}

    public static Optional<SessionAttentionSettings> show(Component owner, SessionAttentionSettings current) {
        var panel = new JPanel(new MigLayout("insets 0", "[][grow,fill]"));
        var trigger = new JComboBox<>(new String[]{"Either trigger", "OSC notification", "Output after silence"});
        trigger.setSelectedIndex(current.trigger().ordinal());
        var activity = new JComboBox<>(new String[]{"Any terminal output", "Changed terminal content", "New lines"});
        activity.setSelectedIndex(current.activity().ordinal());
        var silence = new JSpinner(new SpinnerNumberModel(current.silenceSeconds(), 1, Integer.MAX_VALUE, 1));
        var acknowledgement = new JSpinner(new SpinnerNumberModel(current.acknowledgementSeconds(), 1, Integer.MAX_VALUE, 1));
        var flash = new JCheckBox("Flash taskbar", current.flash());
        var icon = new JCheckBox("Mark session in Connections", current.icon());
        var sound = new JCheckBox("Play session notification sound", current.sound());
        row(panel, "Trigger", trigger);
        row(panel, "Terminal activity", activity);
        row(panel, "Silence before alert (seconds)", silence);
        row(panel, "Acknowledgement time (seconds)", acknowledgement);
        panel.add(flash, "span, wrap");
        panel.add(icon, "span, wrap");
        panel.add(sound, "span, wrap");
        int choice = ResizableOptionPane.showConfirmDialog(owner, panel, "Notification Settings",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) return Optional.empty();
        return Optional.of(new SessionAttentionSettings(Trigger.values()[trigger.getSelectedIndex()],
                Activity.values()[activity.getSelectedIndex()], (int) silence.getValue(),
                (int) acknowledgement.getValue(), flash.isSelected(), icon.isSelected(), sound.isSelected()));
    }

    private static void row(JPanel panel, String text, JComponent control) {
        var label = new JLabel(text);
        label.setLabelFor(control);
        panel.add(label);
        panel.add(control, "wrap");
    }
}
