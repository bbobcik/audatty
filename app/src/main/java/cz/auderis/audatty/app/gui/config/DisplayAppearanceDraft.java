package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.DisplayAppearanceProfile;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.DisplayAppearanceSnapshot;

import java.util.ArrayList;
import java.util.List;

/** Staged display profiles for a single settings editor. */
final class DisplayAppearanceDraft {
    private List<DisplayAppearanceProfile> profiles;

    DisplayAppearanceDraft(List<DisplayAppearanceProfile> profiles) { replace(profiles); }

    List<DisplayAppearanceProfile> profiles() { return profiles; }

    void replace(List<DisplayAppearanceProfile> values) { profiles = List.copyOf(values); }

    void saveCurrent(DisplayId editingDisplay, DisplayId currentDisplay, String label, DisplayAppearanceSnapshot snapshot) {
        if (editingDisplay == null || !editingDisplay.equals(currentDisplay)) {
            throw new IllegalArgumentException("The reference display changed. Return to the original display before saving.");
        }
        var updated = new ArrayList<>(profiles);
        var replacement = new DisplayAppearanceProfile(currentDisplay, label, snapshot);
        for (int index = 0; index < updated.size(); index++) {
            if (updated.get(index).display().equals(currentDisplay)) {
                updated.set(index, replacement);
                replace(updated);
                return;
            }
        }
        updated.add(replacement);
        replace(updated);
    }

    void remove(DisplayId selected) { replace(profiles.stream().filter(row -> !row.display().equals(selected)).toList()); }
}
