package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.DisplayAppearanceProfile;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JButton;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.util.List;
import java.util.function.Supplier;

@Slf4j
@SuppressWarnings("serial") // Editor components never enter persisted settings.
final class DisplayAppearanceButton extends JButton {
    static final String PROFILES = "displayAppearanceProfiles";
    private final transient DisplayAppearanceDraft draft;

    DisplayAppearanceButton(DisplayAppearanceDraft draft, Supplier<DisplayAppearanceDialog.Context> contextForCurrentAppearance) {
        super("Display Appearance…");
        this.draft = draft;
        addActionListener(event -> {
            DisplayAppearanceDialog.Context context;
            try {
                context = contextForCurrentAppearance.get();
            } catch (IllegalArgumentException invalidAppearance) {
                var recovery = "Correct the invalid fields in Appearance, then reopen Display Appearance.";
                log.warn("Open Display Appearance reason=INVALID_APPEARANCE_DRAFT. {}", recovery);
                ResizableOptionPane.showMessageDialog(this, recovery, "Display Appearance", JOptionPane.WARNING_MESSAGE);
                return;
            }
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
