package cz.auderis.audatty.settings;

public record PresentationSettings(
        String titleFontFamily,
        int titleFontSize,
        String titleForegroundColor,
        String titleBackgroundColor,
        boolean showSpecialKeys
) {

    public PresentationSettings {
        if (titleFontFamily == null || titleFontFamily.isBlank()) {
            titleFontFamily = "Monospaced";
        }
        if (titleFontSize <= 0) {
            titleFontSize = 28;
        }
        titleForegroundColor = normalizedColor(titleForegroundColor, "Presentation title foreground color");
        titleBackgroundColor = normalizedColor(titleBackgroundColor, "Presentation title background color");
    }

    public static PresentationSettings defaults() {
        return new PresentationSettings("Monospaced", 28, null, null, false);
    }

    private static String normalizedColor(String value, String label) {
        if (value != null && value.isBlank()) {
            return null;
        }
        if (value != null && !value.matches("#[0-9a-fA-F]{6}")) {
            throw new IllegalArgumentException(label + " must use #RRGGBB format");
        }
        return value;
    }
}
