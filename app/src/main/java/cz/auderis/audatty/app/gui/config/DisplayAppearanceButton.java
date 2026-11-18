package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.DisplayAppearanceProfile;

import javax.swing.JButton;
import javax.swing.SwingUtilities;
import java.util.List;

@SuppressWarnings("serial") // Editor components never enter persisted settings.
final class DisplayAppearanceButton extends JButton {
    static final String PROFILES = "displayAppearanceProfiles";
    private final transient DisplayAppearanceDraft draft;

    DisplayAppearanceButton(DisplayAppearanceDraft draft, DisplayAppearanceDialog.Context context) {
        super("Display Appearance…");
        this.draft = draft;
        addActionListener(event -> {
            var before = draft.profiles();
            DisplayAppearanceDialog.show(SwingUtilities.getWindowAncestor(this), draft, context);
            firePropertyChange(PROFILES, before, draft.profiles());
        });
    }

    List<DisplayAppearanceProfile> profiles() { return draft.profiles(); }
    void reset(List<DisplayAppearanceProfile> profiles) {
        var before = draft.profiles();
        draft.replace(profiles);
        firePropertyChange(PROFILES, before, draft.profiles());
    }
}
