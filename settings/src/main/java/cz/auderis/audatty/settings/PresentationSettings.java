package cz.auderis.audatty.settings;

/**
 * Carries presentation settings data across persisted settings boundaries.
 */

public record PresentationSettings(
        String titleFontFamily,
        int titleFontSize,
        String titleForegroundColor,
        String titleBackgroundColor,
        boolean showSpecialKeys,
        String titleFontFace
) {
    public PresentationSettings(String titleFontFamily, int titleFontSize, String titleForegroundColor,
                                String titleBackgroundColor, boolean showSpecialKeys) {
        this(titleFontFamily, titleFontSize, titleForegroundColor, titleBackgroundColor, showSpecialKeys, null);
    }

    public PresentationSettings {
        if (titleFontFace != null && titleFontFace.isBlank()) titleFontFace = null;
        if (titleFontFamily == null || titleFontFamily.isBlank()) {
            titleFontFamily = "Monospaced";
        }
        if (titleFontSize <= 0) {
            titleFontSize = 28;
        }
        titleForegroundColor = normalizedColor(titleForegroundColor, "Presentation title foreground color");
        titleBackgroundColor = normalizedColor(titleBackgroundColor, "Presentation title background color");
    }

    /**
     * Coordinates the normalized color helper behavior for the surrounding workflow.
     */
    private static String normalizedColor(String value, String label) {
        if (value != null && value.isBlank()) {
            return null;
        }
        if (value != null && !value.matches("#[0-9a-fA-F]{6}")) {
            throw new IllegalArgumentException(label + " must use #RRGGBB format");
        }
        return value;
    }

    /**
     * Handles the defaults operation.
     */
    public static PresentationSettings defaults() {
        return new PresentationSettings("Monospaced", 28, null, null, false);
    }
}
