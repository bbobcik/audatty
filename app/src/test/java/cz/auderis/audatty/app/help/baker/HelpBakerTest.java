package cz.auderis.audatty.app.help.baker;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HelpBakerTest {
    private static final String TOPIC = "# Sample\n\nText\n\n![](img/sample.svg)\n";
    private static final String SVG = """
            <svg xmlns="http://www.w3.org/2000/svg" width="40" height="20" viewBox="0 0 40 20" font-family="DejaVu Sans">
              <title>A described image</title>
              <image href="screens/shot.png" x="0" y="0" width="40" height="20"/>
            </svg>
            """;
    private static final String CATALOG = """
            {"sections": [{"id": "s", "title": "S", "topics": [
              {"id": "a.sample", "title": "Sample", "type": "reference"},
              {"id": "a.other", "title": "Other", "type": "reference"}
            ]}],
            "externalSites": ["example.com"],
            "screenshots": [
              {"file": "shot.png", "alt": "A green capture", "version": "1"}
            ]}
            """;
    private static final String LICENSES = """
            {"texts": [
              {"id": "mit", "title": "MIT License", "file": "licenses/mit.txt"}
            ],
            "components": [
              {"name": "Library", "license": "MIT", "texts": ["mit"], "copyright": "Someone", "artifacts": ["group:library"]}
            ]}
            """;

    @TempDir Path work;
    private Path language;

    @BeforeEach
    void createSources() throws IOException {
        language = work.resolve("help/en");
        Files.createDirectories(language.resolve("img/screens"));
        Path fonts = Files.createDirectories(work.resolve("help/fonts"));
        for (String font : new String[]{"DejaVuSans.ttf", "DejaVuSans-Bold.ttf"}) {
            Files.copy(Path.of("src/main/help/fonts", font), fonts.resolve(font));
        }
        Files.createDirectories(work.resolve("help/licenses"));
        Files.writeString(work.resolve("help/licenses/mit.txt"), "Permission <granted> " + "word ".repeat(40));
        Files.writeString(work.resolve("help/licenses.json"), LICENSES);
        Files.writeString(language.resolve("catalog.json"), CATALOG);
        Files.writeString(language.resolve("a.sample.md"), TOPIC);
        Files.writeString(language.resolve("a.other.md"), "# Other\n\nText\n");
        Files.writeString(language.resolve("img/sample.svg"), SVG);
        capture(80, 40);
    }

    private void capture(int width, int height) throws IOException {
        var shot = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = shot.createGraphics();
        graphics.setColor(Color.GREEN);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        ImageIO.write(shot, "png", language.resolve("img/screens/shot.png").toFile());
    }

    @ParameterizedTest
    @ValueSource(ints = {100, 125, 150, 200})
    void drawsTheLinkedScreenshotAtEveryScale(int scale) throws IOException {
        bake();

        assertGreen("sample-" + scale, 40 * scale / 100, 20 * scale / 100);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
              80,  40, shot-100,        40,  20
              80,  40, shot-200,        80,  40
            1600, 800, shot-100,       640, 320
            1600, 800, shot-200,      1280, 640
            1600, 800, shot-full-100,  800, 400
            1600, 800, shot-full-200, 1600, 800
            """)
    void reducesAWideScreenshotAndLinksItsFullSize(int captureWidth, int captureHeight, String image, int width, int height)
            throws IOException {
        capture(captureWidth, captureHeight);
        Files.delete(language.resolve("img/sample.svg"));
        Files.writeString(language.resolve("a.sample.md"), "# Sample\n\nText\n\n![](img/screens/shot.png)\n");

        bake();

        assertGreen(image, width, height);
        assertThat(Files.readString(work.resolve("out/en/a.sample.html")).contains("href=\"image:img/shot-full.png\""))
                .isEqualTo(captureWidth > 1280);
    }

    private void assertGreen(String name, int width, int height) throws IOException {
        var image = ImageIO.read(work.resolve("out/en/img/" + name + ".png").toFile());
        assertThat(image.getWidth()).isEqualTo(width);
        assertThat(image.getHeight()).isEqualTo(height);
        assertThat(new Color(image.getRGB(width / 2, height / 2))).isEqualTo(Color.GREEN);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Choose {menu:session.capture}. | Choose {menu:session.capture}.             | Choose
            See {topic:a.other} now.       | See <a href="help:a.other">Other</a> now.  | See Other now.
            [Site](https://example.com/a)  | <a href="https://example.com/a">Site</a>   | Site
            Type `{name}` here.            | Type <code>{name}</code> here.             | {name}
            {shortcuts}                    | <p>{shortcuts}</p>                         | A described image
            {licenses}                     | <a href="help:license.mit">MIT License</a> | A described image
            """)
    void convertsReferences(String markdown, String html, String indexed) throws IOException {
        Files.writeString(language.resolve("a.sample.md"), TOPIC + "\n" + markdown + "\n");

        bake();

        assertThat(work.resolve("out/en/a.sample.html")).content()
                .contains("src=\"img/sample.png\"", "width=\"40\"", "height=\"20\"", html);
        assertThat(work.resolve("out/en/index.json")).content()
                .contains("A described image", indexed).doesNotContain("sample.svg", "screenshots", "externalSites", "{menu");
    }

    @Test
    void bakesEachLicenseTextAsAPage() throws IOException {
        bake();

        assertThat(work.resolve("out/en/license.mit.html")).content().contains("MIT License", "Permission &lt;granted&gt;");
        assertThat(work.resolve("out/en/index.json")).content().contains("\"license.mit\"", "\"Library\"");
    }

    static Stream<Arguments> namesTheFileAndLineOfAProblem() {
        return Stream.of(
                topic("# Sample\n\n<object classid=\"x\"></object>\n", 3, "raw HTML"),
                topic("# Sample\n\nOne\ntwo <b>three</b>\n", 4, "raw HTML"),
                topic("# Sample\n\nA\n\n![](img/absent.svg)\n", 5, "does not exist"),
                topic("# Sample\n\nA\n\n![](https://example.com/a.svg)\n", 5, ""),
                topic("# Wrong\n", 1, "catalog title"),
                topic("# Sample\n\nSee {topic:a.absent}.\n", 3, "a.absent"),
                topic("# Sample\n\nSee {topics:a.other}.\n", 3, "topics"),
                topic("# Sample\n\nSee {licenses}.\n", 3, "licenses"),
                topic("# Sample\n\n[A](https://example.org/)\n", 3, "externalSites"),
                topic("# Sample\n\n[A](http://example.com/)\n", 3, ""),
                topic("# Sample\n\n[A](a.other.md)\n", 3, ""),
                Arguments.of("en/a.sample.md", "# Sample\n\nText\n", "sample.svg", ""),
                Arguments.of("en/a.unlisted.md", "# Unlisted\n", "a.unlisted.md", "catalog.json"),
                Arguments.of("en/catalog.json", CATALOG.replaceFirst("reference", "task"), "a.sample.md", "Before you start"),
                Arguments.of("en/catalog.json", CATALOG.replaceFirst("reference", "concept"), "a.sample.md", "Why it matters"),
                Arguments.of("en/catalog.json", CATALOG.replaceFirst("reference", "essay"), "catalog.json:2", ""),
                Arguments.of("en/catalog.json", CATALOG.replace("a.other", "a.absent"), "catalog.json:3", "a.absent"),
                Arguments.of("en/catalog.json", CATALOG.replace("a.other", "a.sample"), "catalog.json", "a.sample"),
                Arguments.of("en/catalog.json", CATALOG.replace("A green capture", ""), "catalog.json:7", "alt"),
                Arguments.of("en/catalog.json", CATALOG.replace("shot.png", "absent.png"), "catalog.json:7", "absent.png"),
                Arguments.of("en/catalog.json", CATALOG.replaceAll("(?m)^.*shot.png.*\n", ""), "shot.png", ""),
                Arguments.of("en/img/screens/shot.png", "not an image", "shot.png", "readable PNG"),
                svg("<image", "<foreignObject/><image", "sample.svg:3", "<foreignObject>"),
                svg("<image", "<style/><image", "sample.svg:3", "<style>"),
                svg("<image", "<g font-family=\"Arial\"/><image", "sample.svg:3", "Arial"),
                svg("screens/shot.png", "https://example.com/a.png", "sample.svg:3", "PNG"),
                svg("shot.png", "absent.png", "sample.svg:3", "PNG"),
                svg("<image href=\"screens/shot.png\" x=\"0\" y=\"0\" width=\"40\" height=\"20\"/>", "", "shot.png", ""),
                svg("<title>A described image</title>", "", "sample.svg:1", "<title>"),
                svg("40", "42", "sample.svg:1", "divisible"),
                svg("</svg>", "", "sample.svg:", "valid XML"),
                Arguments.of("licenses.json", LICENSES.replace("group:library", "group:removed"), "licenses.json", "group:removed"),
                Arguments.of("licenses.json", LICENSES.replace("\"group:library\"", ""), "licenses.json", "group:library"),
                Arguments.of("licenses.json", LICENSES.replace("mit.txt", "absent.txt"), "licenses.json", ""));
    }

    private static Arguments topic(String content, int line, String reason) {
        return Arguments.of("en/a.sample.md", content, "a.sample.md:" + line, reason);
    }

    private static Arguments svg(String old, String replacement, String location, String reason) {
        return Arguments.of("en/img/sample.svg", SVG.replace(old, replacement), location, reason);
    }

    @ParameterizedTest
    @MethodSource
    void namesTheFileAndLineOfAProblem(String file, String content, String location, String reason) throws IOException {
        Files.writeString(work.resolve("help").resolve(file), content);

        assertThatThrownBy(this::bake).isInstanceOf(HelpSourceException.class).hasMessageContainingAll(location, reason);
    }

    private void bake() throws IOException {
        new HelpBaker(work.resolve("help"), work.resolve("out"), Set.of("group:library")).bake();
    }
}
