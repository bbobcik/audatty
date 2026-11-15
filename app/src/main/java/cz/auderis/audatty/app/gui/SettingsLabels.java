package cz.auderis.audatty.app.gui;

import cz.auderis.audatty.settings.FontRenderingMode;
import cz.auderis.audatty.settings.PastePolicy;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** Display names for configuration choices, independent of their persisted codes. */
public final class SettingsLabels {
    private SettingsLabels() {
    }

    public static String choice(Object value) {
        return switch (value) {
            case FontRenderingMode mode -> switch (mode) {
                case NORMAL -> "Normal";
                case ANTIALIAS -> "Antialiasing";
                case CLEAR_TYPE -> "ClearType";
            };
            case PastePolicy policy -> switch (policy) {
                case CONFIRM_MULTILINE -> "Confirm multiline paste";
                case PASTE_IMMEDIATELY -> "Paste immediately";
                case REJECT_MULTILINE -> "Reject multiline paste";
            };
            case Enum<?> option -> Arrays.stream(option.name().toLowerCase(Locale.ROOT).split("_"))
                    .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
                    .collect(Collectors.joining(" "));
            case null -> "None";
            default -> value.toString();
        };
    }
}
