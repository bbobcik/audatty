package cz.auderis.audatty.app.gui.dialog;

import cz.auderis.audatty.settings.PresentationSettings;
import cz.auderis.audatty.settings.TerminalPreferences;

import java.awt.Font;
import java.util.Locale;

/** A family and optional exact face, with an independent point size. */
public record FontChoice(String family, String face, int size) {
    public FontChoice {
        if (family == null || family.isBlank()) family = Font.MONOSPACED;
    }

    public static FontChoice terminal(TerminalPreferences preferences) {
        return new FontChoice(preferences.fontFamily(), preferences.fontFace(), preferences.fontSize());
    }

    public static FontChoice title(PresentationSettings preferences) {
        return new FontChoice(preferences.titleFontFamily(), preferences.titleFontFace(), preferences.titleFontSize());
    }

    public Font font() {
        return font(Font.PLAIN);
    }

    public Font font(int defaultStyle) {
        if (FixedWidthFonts.isBundledFamily(family)) {
            Font bundled = FixedWidthFonts.bundledFace(face, defaultStyle, size);
            return bundled == null ? FixedWidthFonts.defaultFont(size) : bundled;
        }
        Font exact = exactFace(face, size);
        return exact == null ? new Font(family, defaultStyle, size) : exact;
    }

    public String variantLabel() {
        return face == null ? "Regular" : variantLabel(family, face);
    }

    static String variantLabel(String family, String face) {
        if (face.equalsIgnoreCase(family) || face.equalsIgnoreCase(family + ".plain")) return "Regular";
        if (face.regionMatches(true, 0, family + " ", 0, family.length() + 1)) {
            return face.substring(family.length() + 1);
        }
        if (face.regionMatches(true, 0, family + ".", 0, family.length() + 1)) {
            return switch (face.substring(family.length() + 1).toLowerCase(Locale.ROOT)) {
                case "bold" -> "Bold";
                case "italic" -> "Italic";
                case "bolditalic" -> "Bold Italic";
                default -> face;
            };
        }
        return face;
    }

    static Font exactFace(String face, int size) {
        if (face == null || face.isBlank()) return null;
        Font font = new Font(face, Font.PLAIN, size);
        return face.equalsIgnoreCase(font.getFontName(Locale.ROOT)) || face.equalsIgnoreCase(font.getFontName())
                ? font : null;
    }
}
