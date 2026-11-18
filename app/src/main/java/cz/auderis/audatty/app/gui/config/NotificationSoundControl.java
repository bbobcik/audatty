package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.settings.SessionAttentionSettings.SoundCue;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

@SuppressWarnings("serial")
final class NotificationSoundControl extends JPanel {
    private final JTextField selection = new JTextField();
    private final JButton change = new JButton("Choose Sound…");

    NotificationSoundControl(BiConsumer<SoundCue, Consumer<String>> preview) {
        super(GuiLayouts.inlineField());
        setOpaque(false);
        var summary = new JLabel();
        summary.putClientProperty("html.disable", true);
        ConfigurationFormFields.SimpleDocumentListener refresh = () -> {
            var cue = cue();
            summary.setText(NotificationSoundDialog.describe(cue));
            summary.setToolTipText(cue.file());
        };
        selection.getDocument().addDocumentListener(refresh);
        refresh.update();
        change.addActionListener(_ -> NotificationSoundDialog.edit(this, cue(), preview).ifPresent(this::setCue));
        add(summary, "wmin 0");
        add(change, "left");
    }

    JTextField selection() { return selection; }
    SoundCue cue() { return NotificationPreferencesEdit.decodeSound(selection.getText()); }
    void setCue(SoundCue cue) { selection.setText(NotificationPreferencesEdit.encodeSound(cue)); }
    void enableChoice(boolean enabled) { change.setEnabled(enabled); }
}
