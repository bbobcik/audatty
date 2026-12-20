package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;

import java.util.Objects;

/** Enables remembering the main window's position on the identified display. */
public record DisplayPositionPreference(DisplayId display, String label) {
    public DisplayPositionPreference {
        Objects.requireNonNull(display);
        label = Objects.requireNonNullElse(label, "").strip();
    }
}
