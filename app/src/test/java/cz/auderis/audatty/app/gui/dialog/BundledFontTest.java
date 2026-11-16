package cz.auderis.audatty.app.gui.dialog;

import cz.auderis.audatty.settings.TerminalPreferences;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.Font;
import java.awt.font.FontRenderContext;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

class BundledFontTest {
    @ParameterizedTest
    @ValueSource(strings = {"ASCII\n\tPříkaz ─", "中文\n\t123"})
    void keepsTheBundledFontUnlessTheLogicalFontCanRenderMissingText(String sample) {
        Font bundled = FixedWidthFonts.defaultFont(17);
        Font logical = new Font(Font.MONOSPACED, Font.PLAIN, 17);
        var visible = sample.replace("\n", "").replace("\t", "");
        Font expected = bundled.canDisplayUpTo(visible) >= 0 && logical.canDisplayUpTo(visible) < 0 ? logical : bundled;
        Font resolved = FixedWidthFonts.forText(bundled, sample);
        assertThat(resolved.getFamily(Locale.ROOT)).isEqualTo(expected.getFamily(Locale.ROOT));
        assertThat(resolved.getSize2D()).isEqualTo(17f);
    }
    @ParameterizedTest
    @CsvSource({
            "Missing Fixture Font,,DejaVu Sans Mono,The saved font is unavailable.",
            "SansSerif,,DejaVu Sans Mono,The saved font is proportional.",
            "Monospaced,Missing Fixture Face,Monospaced,The saved font style is unavailable.",
            "DejaVu Sans Mono,Missing Fixture Face,DejaVu Sans Mono,The saved font style is unavailable."
    })
    void usesAFixedWidthFallbackWithRecoveryGuidance(String family, String face, String expected, String guidance) {
        var resolved = FixedWidthFonts.resolve(new FontChoice(family, face, 21));
        assertThat(resolved.font().getFamily(Locale.ROOT)).isEqualTo(expected);
        assertThat(resolved.font().getSize()).isEqualTo(21);
        assertThat(resolved.guidance()).startsWith(guidance).contains("Appearance");
    }

    @ParameterizedTest
    @CsvSource({"DejaVu Sans Mono", "DejaVu Sans Mono Bold", "DejaVu Sans Mono Oblique", "DejaVu Sans Mono Bold Oblique"})
    void rendersTheBundledFacesAndTheirFixedWidthGlyphs(String face) {
        String family = TerminalPreferences.defaults().fontFamily();
        assertThat(family).isEqualTo("DejaVu Sans Mono");
        var font = new FontChoice(family, face, 17).font();

        assertThat(font.getFamily(Locale.ROOT)).isEqualTo("DejaVu Sans Mono");
        assertThat(font.getFontName(Locale.ROOT)).isEqualTo(face);
        assertThat(font.getSize()).isEqualTo(17);
        assertThat(font.canDisplayUpTo("Příliš žluťoučký kůň ┌─┬─┐│└┘")).isEqualTo(-1);
        var context = new FontRenderContext(null, true, true);
        assertThat(font.getStringBounds("iiii", context).getWidth())
                .isEqualTo(font.getStringBounds("WWWW", context).getWidth());
    }
}
