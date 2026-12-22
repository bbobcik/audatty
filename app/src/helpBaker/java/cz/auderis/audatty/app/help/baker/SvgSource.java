package cz.auderis.audatty.app.help.baker;

import javax.imageio.ImageIO;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Rejects SVG content that would be drawn differently elsewhere, or not at all. */
final class SvgSource {
    private static final Set<String> REJECTED = Set.of("foreignObject", "script", "style");
    private static final Pattern SCREEN = Pattern.compile("screens/[a-z0-9-]+\\.png");

    /** @param screenshots file names of the linked captures */
    record Info(int width, int height, String title, Set<String> screenshots) {}

    private SvgSource() {}

    static Info check(Path file, Path screens, String fontFamily) throws IOException {
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        Info size = null;
        String title = "";
        var screenshots = new HashSet<String>();
        try (var input = Files.newInputStream(file)) {
            var xml = factory.createXMLStreamReader(input);
            while (xml.hasNext()) {
                if (xml.next() != XMLStreamConstants.START_ELEMENT) continue;
                int line = xml.getLocation().getLineNumber();
                String element = xml.getLocalName();
                if (REJECTED.contains(element)) throw new HelpSourceException(file, line, "Remove the <" + element + "> element.");
                checkAttributes(file, line, xml, screens, fontFamily, screenshots);
                if (size == null) {
                    size = size(file, line, xml, fontFamily);
                } else if (element.equals("title") && title.isEmpty()) {
                    title = xml.getElementText().strip();
                }
            }
        } catch (XMLStreamException invalid) {
            throw new HelpSourceException(file, invalid.getLocation() == null ? 1 : invalid.getLocation().getLineNumber(),
                    "The SVG file is not valid XML.");
        }
        if (size == null || title.isEmpty()) throw new HelpSourceException(file, 1, "Add a <title> that describes the image.");
        return new Info(size.width(), size.height(), title, screenshots);
    }

    private static Info size(Path file, int line, XMLStreamReader root, String fontFamily) {
        String width = root.getAttributeValue(null, "width");
        String height = root.getAttributeValue(null, "height");
        if (width == null || height == null || !width.matches("\\d{1,4}") || !height.matches("\\d{1,4}")
                || !("0 0 " + width + " " + height).equals(root.getAttributeValue(null, "viewBox"))) {
            throw new HelpSourceException(file, line, "Give the root element a whole width and height, and the matching viewBox.");
        }
        if (!fontFamily.equals(root.getAttributeValue(null, "font-family"))) {
            throw new HelpSourceException(file, line, "Set font-family=\"" + fontFamily + "\" on the root element.");
        }
        return new Info(Integer.parseInt(width), Integer.parseInt(height), "", Set.of());
    }

    /** JSVG draws a placeholder instead of reporting an image it cannot read. */
    private static boolean isReadable(Path image) throws IOException {
        return Files.isRegularFile(image) && ImageIO.read(image.toFile()) != null;
    }

    private static void checkAttributes(Path file, int line, XMLStreamReader xml, Path screens, String fontFamily,
                                        Set<String> screenshots) throws IOException {
        for (int index = 0; index < xml.getAttributeCount(); index++) {
            String name = xml.getAttributeLocalName(index);
            String value = xml.getAttributeValue(index);
            if (name.equals("style")) {
                throw new HelpSourceException(file, line, "Use presentation attributes instead of style.");
            }
            if (name.equals("font-family") && !value.equals(fontFamily)) {
                throw new HelpSourceException(file, line, "Use the font family " + fontFamily + ", not " + value + ".");
            }
            boolean local = value.startsWith("#");
            if (name.equals("href") && !local
                    && !(xml.getLocalName().equals("image") && SCREEN.matcher(value).matches()
                         && isReadable(screens.resolveSibling(value)))) {
                throw new HelpSourceException(file, line, "Link only to elements of this file or to a readable PNG in screens/.");
            }
            if (name.equals("href") && !local) screenshots.add(value.substring("screens/".length()));
            if (value.contains("url(") && !value.matches("url\\(#[\\w-]+\\)")) {
                throw new HelpSourceException(file, line, "Refer only to elements of this file.");
            }
        }
    }
}
