package cz.auderis.audatty.app.gui.config;

import cz.auderis.audatty.settings.DisplayAppearanceProfile;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.settings.DisplayAppearanceSnapshot;
import cz.auderis.audatty.settings.DisplayPositionPreference;

import java.util.ArrayList;
import java.util.List;

/** Staged display profiles for a single settings editor. */
final class DisplayAppearanceDraft {
    private List<DisplayAppearanceProfile> profiles;
    private List<DisplayPositionPreference> positionPreferences;

    DisplayAppearanceDraft(List<DisplayAppearanceProfile> profiles) { this(profiles, List.of()); }

    DisplayAppearanceDraft(List<DisplayAppearanceProfile> profiles, List<DisplayPositionPreference> positionPreferences) {
        replace(profiles);
        this.positionPreferences = List.copyOf(positionPreferences);
    }

    List<DisplayAppearanceProfile> profiles() { return profiles; }
    List<DisplayPositionPreference> positionPreferences() { return positionPreferences; }

    boolean remembersPosition(DisplayId display) {
        return positionPreferences.stream().anyMatch(preference -> preference.display().equals(display));
    }

    void rememberPosition(DisplayId display, String label, boolean enabled) {
        if (enabled == remembersPosition(display)) return;
        var updated = new ArrayList<>(positionPreferences);
        if (enabled) updated.add(new DisplayPositionPreference(display, label));
        else updated.removeIf(preference -> preference.display().equals(display));
        positionPreferences = List.copyOf(updated);
    }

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
