package cz.auderis.audatty.app.help.baker;

import com.github.weisj.jsvg.SVGDocument;
import com.github.weisj.jsvg.parser.LoaderContext;
import com.github.weisj.jsvg.parser.SVGLoader;
import com.github.weisj.jsvg.parser.resources.ResourcePolicy;
import com.github.weisj.jsvg.view.ViewBox;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Draws each SVG or screenshot once for every display scale. */
final class ImageBaker {
    static final List<Integer> SCALES = List.of(100, 125, 150, 200);
    /** Sizes divisible by four stay whole at every scale. */
    private static final int GRID = 4;
    private static final int COLUMN_WIDTH = 640;
    private static final int CAPTURE_SCALE = 2;
    private static final Pattern REFERENCE = Pattern.compile("img/(screens/)?([a-z0-9-]+)\\.(svg|png)");

    /** @param fullSource the image at its own size when {@code source} is reduced, otherwise null */
    record Baked(String source, int width, int height, String alt, String fullSource) {}

    private final Path sources;
    private final Path output;
    private final String fontFamily;
    private final Map<String, String> screenshots;
    private final Set<String> unusedScreenshots;
    private final Map<String, Baked> baked = new HashMap<>();

    /** @param screenshots alternative texts by file name */
    ImageBaker(Path sources, Path output, String fontFamily, Map<String, String> screenshots) {
        this.sources = sources;
        this.output = output;
        this.fontFamily = fontFamily;
        this.screenshots = screenshots;
        unusedScreenshots = new TreeSet<>(screenshots.keySet());
    }

    Baked bake(Path topic, int line, String destination) throws IOException {
        var reference = REFERENCE.matcher(destination);
        if (!reference.matches() || (reference.group(1) != null) != reference.group(3).equals("png")) {
            throw new HelpSourceException(topic, line, "Refer to an SVG file in img/ or a PNG file in img/screens/, not \"" + destination + "\".");
        }
        if (!Files.isRegularFile(sources.resolve(destination.substring("img/".length())))) {
            throw new HelpSourceException(topic, line, "The image " + destination + " does not exist.");
        }
        var known = baked.get(destination);
        if (known != null) return known;
        String name = reference.group(2);
        var result = reference.group(3).equals("svg") ? drawing(name) : screenshot(name);
        for (var other : baked.values()) {
            if (other.source().equals(result.source())) {
                throw new HelpSourceException(topic, line, "Another image is also named " + name + ". Rename one of them.");
            }
        }
        baked.put(destination, result);
        return result;
    }

    /** An image that no topic shows would grow old unnoticed. */
    void checkAllUsed() throws IOException {
        try (var files = Files.list(sources)) {
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                if (!baked.containsKey("img/" + file.getFileName())) throw new HelpSourceException(file, 1, "No topic uses this image.");
            }
        }
        for (String unused : unusedScreenshots) {
            throw new HelpSourceException(sources.resolve("screens").resolve(unused), 1, "No topic uses this screenshot.");
        }
    }

    private Baked drawing(String name) throws IOException {
        Path file = sources.resolve(name + ".svg");
        var info = SvgSource.check(file, sources.resolve("screens"), fontFamily);
        info.screenshots().forEach(unusedScreenshots::remove);
        if (info.width() % GRID != 0 || info.height() % GRID != 0 || info.width() > COLUMN_WIDTH) {
            throw new HelpSourceException(file, 1, "Use a width up to " + COLUMN_WIDTH + " and sizes divisible by " + GRID + ".");
        }
        SVGDocument document = new SVGLoader().load(file.toUri().toURL(),
                LoaderContext.builder().externalResourcePolicy(screenshotsOnly()).build());
        if (document == null) throw new HelpSourceException(file, 1, "The SVG file cannot be drawn.");
        write(name, info.width(), info.height(),
                graphics -> document.render(null, graphics, new ViewBox(info.width(), info.height())));
        return new Baked("img/" + name + ".png", info.width(), info.height(), info.title(), null);
    }

    private Baked screenshot(String name) throws IOException {
        Path file = sources.resolve("screens").resolve(name + ".png");
        unusedScreenshots.remove(name + ".png");
        var capture = ImageIO.read(file.toFile());
        int width = capture.getWidth() / CAPTURE_SCALE;
        int height = capture.getHeight() / CAPTURE_SCALE;
        if (capture.getWidth() % (GRID * CAPTURE_SCALE) != 0 || capture.getHeight() % (GRID * CAPTURE_SCALE) != 0) {
            throw new HelpSourceException(file, 1, "Crop the 200% capture to sizes divisible by " + GRID * CAPTURE_SCALE + ".");
        }
        String alt = screenshots.get(name + ".png");
        if (width <= COLUMN_WIDTH) {
            write(name, capture, width, height);
            return new Baked("img/" + name + ".png", width, height, alt, null);
        }
        int reducedHeight = Math.max(GRID, Math.round((float) height * COLUMN_WIDTH / width / GRID) * GRID);
        write(name, capture, COLUMN_WIDTH, reducedHeight);
        write(name + "-full", capture, width, height);
        return new Baked("img/" + name + ".png", COLUMN_WIDTH, reducedHeight, alt, "img/" + name + "-full.png");
    }

    /** JSVG also passes the resolved address through the policy, which its own relative policy rejects. */
    private ResourcePolicy screenshotsOnly() {
        Path screens = sources.resolve("screens").toAbsolutePath().normalize();
        return new ResourcePolicy() {
            @Override public URI resolveResourceURI(URI document, String reference) {
                return resolveResourceURI(document, URI.create(reference));
            }

            @Override public URI resolveResourceURI(URI document, URI reference) {
                URI resolved = document == null ? reference : document.resolve(reference);
                boolean screenshot = "file".equals(resolved.getScheme()) && screens.equals(Path.of(resolved).normalize().getParent());
                return screenshot ? resolved : null;
            }
        };
    }

    private void write(String name, int width, int height, Consumer<Graphics2D> painter) throws IOException {
        for (int scale : SCALES) {
            write(name, scale, paint(width * scale / 100, height * scale / 100, graphics -> {
                graphics.scale(scale / 100.0, scale / 100.0);
                painter.accept(graphics);
            }));
        }
    }

    private void write(String name, BufferedImage capture, int width, int height) throws IOException {
        for (int scale : SCALES) {
            int targetWidth = width * scale / 100;
            int targetHeight = height * scale / 100;
            var source = capture;
            // Reducing to less than half in one step would skip pixels and break up small text.
            while (source.getWidth() >= 2 * targetWidth && source.getHeight() >= 2 * targetHeight) {
                source = scaled(source, source.getWidth() / 2, source.getHeight() / 2, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            }
            write(name, scale, scaled(source, targetWidth, targetHeight, RenderingHints.VALUE_INTERPOLATION_BICUBIC));
        }
    }

    private static BufferedImage scaled(BufferedImage source, int width, int height, Object interpolation) {
        return paint(width, height, graphics -> {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation);
            graphics.drawImage(source, 0, 0, width, height, null);
        });
    }

    private static BufferedImage paint(int width, int height, Consumer<Graphics2D> painter) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        painter.accept(graphics);
        graphics.dispose();
        return image;
    }

    private void write(String name, int scale, BufferedImage image) throws IOException {
        ImageIO.write(image, "png", output.resolve(name + "-" + scale + ".png").toFile());
    }
}
