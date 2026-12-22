package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.SettingsTabs;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.SessionAttentionSettings;
import cz.auderis.corusco.swing.behavior.BehaviorScope;
import net.miginfocom.swing.MigLayout;

import javax.swing.*;
import java.awt.Component;
import java.util.Optional;
import java.util.function.Supplier;

/** Runtime configuration for the specific session from which the dialog opened. */
public final class SessionSettingsDialog {
    public enum SudoState { UNAVAILABLE, INACTIVE, ACTIVE, PENDING }
    public record SudoActions(Supplier<SudoState> state, Runnable setup, Runnable stop, Runnable review) {}

    private SessionSettingsDialog() {}

    public static Optional<SessionAttentionSettings> show(Component owner, String sessionLabel,
            SessionAttentionSettings current, SudoActions sudoActions) {
        var tabs = new SettingsTabs();
        var notifications = new NotificationPreferencesPanel();
        tabs.addPage("Notifications", notifications, true);
        var sudo = new JPanel(new MigLayout("insets 14, fillx", "[grow]", ""));
        var status = new JLabel();
        var toggle = new JButton();
        var review = new JButton("Review Sudo Request…");
        sudo.add(status, "wrap");
        sudo.add(toggle, "split 2");
        sudo.add(review, "wrap");
        tabs.addPage("Desktop Sudo", sudo, true);
        HelpSurfaces.page(sudo, "session.sudo");
        if (sudoActions.state().get() == SudoState.PENDING) tabs.reveal(sudo);

        var target = new JLabel(sessionLabel);
        target.putClientProperty("html.disable", true);
        Runnable refresh = () -> {
            var state = sudoActions.state().get();
            status.setText(switch (state) {
                case UNAVAILABLE -> "Connect to a verified SSH host to set up Desktop Sudo.";
                case INACTIVE -> "Desktop Sudo is off for this connection.";
                case ACTIVE -> "Desktop Sudo is active for this connection.";
                case PENDING -> "A sudo request is waiting for your review.";
            });
            toggle.setText(state == SudoState.ACTIVE || state == SudoState.PENDING ? "Stop Desktop Sudo" : "Set Up Desktop Sudo…");
            toggle.setEnabled(state != SudoState.UNAVAILABLE);
            review.setEnabled(state == SudoState.PENDING);
            review.setVisible(state == SudoState.PENDING);
        };
        toggle.addActionListener(_ -> {
            switch (sudoActions.state().get()) {
                case INACTIVE -> sudoActions.setup().run();
                case ACTIVE, PENDING -> sudoActions.stop().run();
                case UNAVAILABLE -> { }
            }
            refresh.run();
        });
        review.addActionListener(_ -> {
            if (sudoActions.state().get() == SudoState.PENDING) sudoActions.review().run();
            refresh.run();
        });
        var timer = new Timer(250, _ -> refresh.run());
        refresh.run();
        try (var draft = new NotificationPreferencesEditFormModel(NotificationPreferencesEdit.from(current));
             var scope = new BehaviorScope()) {
            NotificationPreferencesEditBindings.install(notifications, draft, scope);
            timer.start();
            while (ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(new Object[]{target, tabs}, "session.settings"), "Session Settings",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, new String[]{"Save", "Cancel"}, "Save") == 0) {
                if (draft.isCommittable()) return Optional.of(draft.toResult().toSettings());
                ResizableOptionPane.showMessageDialog(owner, "Enter positive whole seconds for both notification intervals.",
                        "Session Settings", JOptionPane.WARNING_MESSAGE);
                tabs.reveal(notifications);
            }
            return Optional.empty();
        } finally {
            timer.stop();
        }
    }
}
