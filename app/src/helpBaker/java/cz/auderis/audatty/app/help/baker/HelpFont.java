package cz.auderis.audatty.app.help.baker;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.GraphicsEnvironment;
import java.awt.font.FontRenderContext;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Supplies the one font family that images may use, so every build machine draws the same text. */
final class HelpFont {
    static final String FAMILY = "DejaVu Sans";
    private static final String SAMPLE = "Sample 0123456789 gjpqy WMwm";

    private HelpFont() {}

    static String load(Path directory) throws IOException {
        for (String file : List.of("DejaVuSans.ttf", "DejaVuSans-Bold.ttf")) {
            Path source = directory.resolve(file);
            Font font;
            // A font loaded from a path keeps its file open on Windows until the JVM exits.
            try (var stream = Files.newInputStream(source)) {
                font = Font.createFont(Font.TRUETYPE_FONT, stream);
            } catch (FontFormatException invalid) {
                throw new IOException("Cannot read the help font " + source, invalid);
            }
            GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(font);
            // An installed font of the same name takes precedence over the supplied one.
            var context = new FontRenderContext(null, true, true);
            var used = new Font(font.getName(), Font.PLAIN, 100);
            if (!used.getStringBounds(SAMPLE, context).equals(font.deriveFont(100f).getStringBounds(SAMPLE, context))) {
                throw new IOException("The installed " + font.getFontName() + " font differs from " + source
                        + ". Remove the installed font from this build machine or update it to the same version.");
            }
        }
        return FAMILY;
    }
}
