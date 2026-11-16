package cz.auderis.audatty.app.gui.dialog;

import cz.auderis.audatty.settings.TerminalPreferences;
import lombok.extern.slf4j.Slf4j;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.font.FontRenderContext;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

/** Resolves fonts for fixed-width views and keeps the bundled faces independent of the OS. */
@Slf4j
public final class FixedWidthFonts {
    private static final String FAMILY = TerminalPreferences.DEFAULT_FONT_FAMILY;
    private static final FontRenderContext METRICS = new FontRenderContext(null, true, true);
    private static final String ASCII = IntStream.rangeClosed(' ', '~')
            .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    private static final Set<Problem> REPORTED = ConcurrentHashMap.newKeySet();

    private FixedWidthFonts() {}

    private static class Bundle {
        private static final List<Font> FONTS = load();

        private static List<Font> load() {
            var fonts = new ArrayList<Font>(4);
            try {
                // The order follows the AWT style bits.
                for (String suffix : List.of("", "-Bold", "-Oblique", "-BoldOblique")) {
                    String resource = "/cz/auderis/audatty/app/fonts/DejaVuSansMono" + suffix + ".ttf";
                    try (var stream = FixedWidthFonts.class.getResourceAsStream(resource)) {
                        if (stream == null) throw new IOException("Missing font resource");
                        Font font = Font.createFont(Font.TRUETYPE_FONT, stream);
                        if (!isFamily(font, FAMILY)) throw new FontFormatException("Unexpected font family");
                        fonts.add(font);
                    }
                }
                return List.copyOf(fonts);
            } catch (IOException | FontFormatException exception) {
                report(Problem.BUNDLE_UNAVAILABLE);
                return List.of();
            }
        }
    }

    static List<Font> bundledFaces() {
        return Bundle.FONTS;
    }

    static boolean isBundledFamily(String family) {
        return FAMILY.equalsIgnoreCase(family);
    }

    static Font bundledFace(String face, int style, int size) {
        var fonts = bundledFaces();
        if (fonts.isEmpty()) return null;
        if (face == null) return fonts.get(style & (Font.BOLD | Font.ITALIC)).deriveFont((float) size);
        return fonts.stream().filter(font -> face.equalsIgnoreCase(font.getFontName(Locale.ROOT)))
                .findFirst().map(font -> font.deriveFont((float) size)).orElse(null);
    }

    public static Font defaultFont(float size) {
        Font font = bundledFace(null, Font.PLAIN, 1);
        return (font == null ? new Font(Font.MONOSPACED, Font.PLAIN, 1) : font).deriveFont(size);
    }

    /** Swing plain-text views use one font, so keep their columns aligned when a fallback is needed. */
    public static Font forText(Font preferred, String text) {
        if (coversText(preferred, text)) return preferred;
        Font fallback = new Font(Font.MONOSPACED, preferred.getStyle(), 1).deriveFont(preferred.getSize2D());
        return coversText(fallback, text) ? fallback : preferred;
    }

    private static boolean coversText(Font font, String text) {
        return text.codePoints().allMatch(codePoint -> Character.isISOControl(codePoint) || font.canDisplay(codePoint));
    }

    public static void verifyBundle() {
        if (bundledFaces().isEmpty()) throw new IllegalStateException(Problem.BUNDLE_UNAVAILABLE.guidance);
    }

    public static Resolution resolve(FontChoice choice) {
        boolean bundled = isBundledFamily(choice.family());
        Font regular = bundled ? bundledFace(null, Font.PLAIN, choice.size())
                : new Font(choice.family(), Font.PLAIN, choice.size());
        if (regular == null) return fallback(choice, Problem.BUNDLE_UNAVAILABLE);
        if (!isFamily(regular, choice.family())) return fallback(choice, Problem.FAMILY_UNAVAILABLE);

        Font exact = choice.face() == null ? null : bundled ? bundledFace(choice.face(), Font.PLAIN, choice.size())
                : FontChoice.exactFace(choice.face(), choice.size());
        boolean faceMissing = choice.face() != null && (exact == null || !isFamily(exact, choice.family()));
        Font selected = exact == null || faceMissing ? regular : exact;
        if (!isFixedWidth(selected)) return fallback(choice, Problem.PROPORTIONAL_FONT);
        return new Resolution(selected, faceMissing ? report(Problem.FACE_UNAVAILABLE) : null);
    }

    static boolean isFixedWidth(Font font) {
        if (font.canDisplayUpTo(ASCII) >= 0) return false;
        var glyphs = font.deriveFont(32f).createGlyphVector(METRICS, ASCII);
        float advance = glyphs.getGlyphMetrics(0).getAdvanceX();
        for (int index = 1; index < glyphs.getNumGlyphs(); index++) {
            if (Math.abs(glyphs.getGlyphMetrics(index).getAdvanceX() - advance) > 0.01f) return false;
        }
        return advance > 0;
    }

    private static boolean isFamily(Font font, String family) {
        return family.equalsIgnoreCase(font.getFamily(Locale.ROOT)) || family.equalsIgnoreCase(font.getFamily());
    }

    private static Resolution fallback(FontChoice choice, Problem problem) {
        return new Resolution(defaultFont(choice.size()), report(problem));
    }

    private static String report(Problem problem) {
        if (REPORTED.add(problem)) log.warn("Resolve fixed-width font failed reason={}. {}", problem, problem.guidance);
        return problem.guidance;
    }

    public record Resolution(Font font, String guidance) {}

    private enum Problem {
        BUNDLE_UNAVAILABLE("DejaVu Sans Mono could not be loaded. Audatty uses Java Monospaced. Reinstall Audatty to restore the bundled font."),
        FAMILY_UNAVAILABLE("The saved font is unavailable. Choose an available fixed-width font in Appearance."),
        FACE_UNAVAILABLE("The saved font style is unavailable. Audatty uses the regular style. Choose an available style in Appearance."),
        PROPORTIONAL_FONT("The saved font is proportional. Choose a fixed-width font in Appearance.");

        private final String guidance;

        Problem(String guidance) {
            this.guidance = guidance;
        }
    }
}
