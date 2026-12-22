package cz.auderis.audatty.app.help.baker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Turns the help sources into the HTML, bitmaps and index that ship with the application. */
public final class HelpBaker {
    static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private static final String LANGUAGE = "en";
    private static final String TOPIC_ID = "[a-z]+(\\.[a-z0-9-]+)+";

    private final Path sources;
    private final Path output;
    private final Set<String> shippedModules;

    /** @param shippedModules every third-party {@code group:name} on the application runtime classpath */
    public HelpBaker(Path sources, Path output, Set<String> shippedModules) {
        this.sources = sources;
        this.output = output;
        this.shippedModules = Set.copyOf(shippedModules);
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 3) throw new IllegalArgumentException("Usage: HelpBaker SOURCES OUTPUT MODULE,MODULE,...");
        try {
            new HelpBaker(Path.of(args[0]), Path.of(args[1]), Set.of(args[2].split(","))).bake();
        } catch (HelpSourceException invalid) {
            System.err.println(invalid.getMessage());
            System.exit(1);
        }
    }

    public void bake() throws IOException {
        Path language = sources.resolve(LANGUAGE);
        Path target = output.resolve(LANGUAGE);
        clear(target);
        Files.createDirectories(target.resolve("img"));

        Path catalogFile = language.resolve("catalog.json");
        var catalog = (ObjectNode) JSON.readTree(Files.readString(catalogFile));
        var titles = titles(catalogFile, catalog);
        checkFiles(language, catalogFile, titles.keySet());

        var licenses = new LicenseBaker(sources, shippedModules);
        var images = new ImageBaker(language.resolve("img"), target.resolve("img"), HelpFont.load(sources.resolve("fonts")),
                Screenshots.read(catalogFile, catalog, language.resolve("img/screens")));
        var topics = new TopicBaker(language, images, titles, externalSites(catalog), licenses.table());
        for (var section : catalog.withArray("sections")) {
            for (var entry : section.withArray("topics")) {
                String id = entry.path("id").asText();
                var topic = topics.bake(id, entry.path("title").asText(), TopicType.of(entry.path("type").asText()));
                Files.writeString(target.resolve(id + ".html"), topic.html(), StandardCharsets.UTF_8);
                var baked = (ObjectNode) entry;
                topic.headings().forEach(baked.putArray("headings")::add);
                baked.put("text", topic.text());
            }
        }
        images.checkAllUsed();
        licenses.write(target, catalog);
        // Only the checks above and the coverage test need these.
        catalog.remove("screenshots");
        catalog.remove("externalSites");
        catalog.remove("exempt");
        Files.writeString(target.resolve("index.json"), JSON.writeValueAsString(catalog).replace("\r\n", "\n"), StandardCharsets.UTF_8);
    }

    private static Map<String, String> titles(Path file, JsonNode catalog) throws IOException {
        var titles = new LinkedHashMap<String, String>();
        for (var section : catalog.path("sections")) {
            for (var topic : section.path("topics")) {
                String id = topic.path("id").asText();
                int line = lineOf(file, "\"" + id + "\"");
                if (!id.matches(TOPIC_ID)) {
                    throw new HelpSourceException(file, line, "Use a topic id such as net.forwarding, not \"" + id + "\".");
                }
                if (topic.path("title").asText().isBlank() || TopicType.of(topic.path("type").asText()) == null) {
                    throw new HelpSourceException(file, line, "Give the topic " + id + " a title and one of the types "
                            + TopicType.names() + ".");
                }
                if (titles.put(id, topic.path("title").asText()) != null) {
                    throw new HelpSourceException(file, line, "The topic " + id + " is listed twice.");
                }
            }
        }
        return titles;
    }

    private static void checkFiles(Path language, Path catalogFile, Set<String> ids) throws IOException {
        for (String id : ids) {
            if (!Files.isRegularFile(language.resolve(id + ".md"))) {
                throw new HelpSourceException(catalogFile, lineOf(catalogFile, "\"" + id + "\""),
                        "The topic file " + id + ".md does not exist.");
            }
        }
        try (var files = Files.list(language)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".md")).sorted().toList()) {
                String name = file.getFileName().toString();
                if (!ids.contains(name.substring(0, name.length() - ".md".length()))) {
                    throw new HelpSourceException(file, 1, "Add this topic to catalog.json.");
                }
            }
        }
    }

    private static Set<String> externalSites(JsonNode catalog) {
        var sites = new HashSet<String>();
        for (var site : catalog.path("externalSites")) sites.add(site.asText());
        return sites;
    }

    static int lineOf(Path file, String text) throws IOException {
        var lines = Files.readAllLines(file);
        for (int index = 0; index < lines.size(); index++) {
            if (lines.get(index).contains(text)) return index + 1;
        }
        return 1;
    }

    private static void clear(Path directory) throws IOException {
        if (!Files.exists(directory)) return;
        try (var files = Files.walk(directory)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
        }
    }
}
