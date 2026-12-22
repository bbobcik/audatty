package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.WorkspaceIcon;
import cz.auderis.audatty.app.gui.dialog.ResizableFileChooser;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.SessionAttentionSettings.SoundCue;
import cz.auderis.audatty.settings.SessionAttentionSettings.SoundMode;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Component;
import java.io.File;
import java.util.Optional;

final class NotificationSoundDialog {
    private NotificationSoundDialog() {}

    static String describe(SoundCue cue) {
        return switch (cue.mode()) {
            case NONE -> "None";
            case DEFAULT -> "Default";
            case CUSTOM -> "Custom · " + new File(cue.file()).getName();
        };
    }

    static Optional<SoundCue> edit(Component owner, SoundCue initial,
            java.util.function.BiConsumer<SoundCue, java.util.function.Consumer<String>> preview) {
        var panel = new JPanel(new MigLayout("insets 0, fillx", "[grow,fill][]", ""));
        var none = new JRadioButton("None");
        var bundled = new JRadioButton("Default");
        var custom = new JRadioButton("Custom");
        var choices = new ButtonGroup();
        for (var button : new JRadioButton[]{none, bundled, custom}) choices.add(button);
        switch (initial.mode()) {
            case NONE -> none.setSelected(true);
            case DEFAULT -> bundled.setSelected(true);
            case CUSTOM -> custom.setSelected(true);
        }
        var file = new JTextField(initial.file(), 26);
        file.setEditable(false);
        file.getAccessibleContext().setAccessibleName("Custom audio file");
        var browse = new JButton("Browse…");
        var play = new JButton(WorkspaceIcon.PLAY);
        play.getAccessibleContext().setAccessibleName("Play sound preview");
        play.setToolTipText("Play sound preview");
        var status = new JTextArea(3, 34);
        status.setOpaque(false);
        status.setEditable(false);
        status.setFont(new JLabel().getFont());
        status.setLineWrap(true);
        status.setWrapStyleWord(true);
        Runnable refresh = () -> {
            file.setEnabled(custom.isSelected());
            browse.setEnabled(custom.isSelected());
            play.setEnabled(!none.isSelected());
            status.setText("");
        };
        for (var button : new JRadioButton[]{none, bundled, custom}) button.addActionListener(_ -> refresh.run());
        browse.addActionListener(_ -> {
            var picker = new ResizableFileChooser();
            picker.setDialogTitle("Choose Notification Sound");
            picker.setFileFilter(new FileNameExtensionFilter("Audio files (WAV, AIFF, AU)", "wav", "aiff", "aif", "au"));
            if (!file.getText().isBlank()) picker.setSelectedFile(new File(file.getText()));
            if (picker.showOpenDialog(panel) == JFileChooser.APPROVE_OPTION) {
                file.setText(picker.getSelectedFile().getAbsolutePath());
                file.setCaretPosition(0);
                status.setText("");
            }
        });
        play.addActionListener(_ -> {
            if (custom.isSelected() && file.getText().isBlank()) {
                status.setText("Choose an audio file to preview.");
            } else {
                status.setText("");
                preview.accept(cue(custom.isSelected(), bundled.isSelected(), file.getText()), status::setText);
            }
        });
        panel.add(none, "span, wrap");
        panel.add(bundled, "span, wrap");
        panel.add(custom, "span, wrap");
        panel.add(file, "wmin 0");
        panel.add(browse, "wrap");
        panel.add(status, "wmin 0");
        panel.add(play, "top");
        refresh.run();
        while (ResizableOptionPane.showConfirmDialog(owner, HelpSurfaces.withHelp(panel, "settings.notifications"), "Notification Sound",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            if (!custom.isSelected() || !file.getText().isBlank()) {
                return Optional.of(cue(custom.isSelected(), bundled.isSelected(), file.getText()));
            }
            status.setText("Choose an audio file for Custom.");
        }
        return Optional.empty();
    }

    private static SoundCue cue(boolean custom, boolean bundled, String file) {
        return custom ? new SoundCue(SoundMode.CUSTOM, file) : bundled ? SoundCue.DEFAULT : SoundCue.NONE;
    }
}
