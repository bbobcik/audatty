package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.GuiLayouts;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.SessionAttentionSettings;
import cz.auderis.corusco.swing.behavior.BehaviorScope;

import javax.swing.*;
import java.awt.Component;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

@SuppressWarnings("serial")
public final class ScopedNotificationsPanel extends JPanel {
    static final String POLICY = "notificationPolicy";
    private final transient Supplier<SessionAttentionSettings> inherited;
    private final JLabel policyState = new JLabel();
    private final JLabel trigger = new JLabel();
    private final JLabel silence = new JLabel();
    private final JLabel duration = new JLabel();
    private final JLabel sound = new JLabel();
    private final JButton inherit = new JButton("Use Inherited Policy");

    public ScopedNotificationsPanel(SessionAttentionSettings initial, Supplier<SessionAttentionSettings> inherited,
                                    Predicate<SessionAttentionSettings> apply) {
        super(GuiLayouts.settingsForm("[left]16[0,grow,fill]"));
        this.inherited = inherited;
        setOpaque(false);
        sound.putClientProperty("html.disable", true);
        add(new JLabel("Policy"));
        add(policyState, "left, wrap");
        add(new JLabel("Trigger"));
        add(trigger, "left, wrap");
        add(new JLabel("Quiet interval"));
        add(silence, "left, wrap");
        add(new JLabel("Badge duration"));
        add(duration, "left, wrap");
        add(new JLabel("Notification sound"));
        add(sound, "left, wmin 0, wrap");
        var edit = new JButton("Edit Policy…");
        edit.addActionListener(_ -> edit(this, effective()).ifPresent(value -> {
            if (apply.test(value)) setPolicy(value);
        }));
        inherit.addActionListener(_ -> {
            if (apply.test(null)) setPolicy(null);
        });
        add(edit, "span, split 2, gaptop 10");
        add(inherit, "wrap");
        setPolicy(initial);
    }

    SessionAttentionSettings policy() { return (SessionAttentionSettings) getClientProperty(POLICY); }

    private SessionAttentionSettings effective() { return policy() == null ? inherited.get() : policy(); }

    void setPolicy(SessionAttentionSettings policy) {
        putClientProperty(POLICY, policy);
        var effective = effective();
        policyState.setText(policy == null ? "Inherited" : "Override");
        trigger.setText(switch (effective.trigger()) {
            case EITHER -> "OSC notification or output after silence";
            case OSC -> "OSC notification";
            case ACTIVITY -> "Output after silence";
        });
        silence.setText(effective.trigger() == SessionAttentionSettings.Trigger.OSC
                ? "Unused by OSC notifications" : effective.silenceSeconds() + " seconds");
        duration.setText(effective.icon() ? effective.acknowledgementSeconds() + " seconds in foreground" : "Badge disabled");
        sound.setText(NotificationSoundDialog.describe(effective.soundCue()));
        sound.setToolTipText(effective.soundCue().file());
        inherit.setEnabled(policy != null);
    }

    private static Optional<SessionAttentionSettings> edit(Component owner, SessionAttentionSettings settings) {
        var view = new NotificationPreferencesPanel();
        try (var draft = new NotificationPreferencesEditFormModel(NotificationPreferencesEdit.from(settings));
             var scope = new BehaviorScope()) {
            NotificationPreferencesEditBindings.install(view, draft, scope);
            while (ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(view, "session.notify"), "Notification Policy", JOptionPane.DEFAULT_OPTION,
                    JOptionPane.PLAIN_MESSAGE, null, new String[]{"Apply", "Cancel"}, "Apply") == 0) {
                if (draft.isCommittable()) return Optional.of(draft.toResult().toSettings());
                ResizableOptionPane.showMessageDialog(owner, "Enter positive whole seconds for both notification intervals.",
                        "Notification Policy", JOptionPane.WARNING_MESSAGE);
            }
            return Optional.empty();
        }
    }
}
