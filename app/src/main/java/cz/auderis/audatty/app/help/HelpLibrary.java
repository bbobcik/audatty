package cz.auderis.audatty.app.help;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** The baked help content that ships with the application. */
public final class HelpLibrary {
    private static final String ROOT = "en/";

    /** Topics in reading order. */
    public record Section(String id, String title, List<Topic> topics) {}

    /** @param text the plain topic text, used only for searching */
    public record Topic(String id, String title, String type, List<String> keywords, List<String> surfaces,
                        List<String> headings, String text) {}

    /** A page that is reachable only through a link, such as a license text. */
    public record Page(String id, String title) {}

    public record License(String name, String license) {}

    record Index(List<Section> sections, List<Page> pages, List<License> licenses) {}

    private final Index index;
    private final Map<String, String> titles = new LinkedHashMap<>();

    HelpLibrary(Index index) {
        this.index = index;
        index.sections().forEach(section -> section.topics().forEach(topic -> titles.put(topic.id(), topic.title())));
        index.pages().forEach(page -> titles.put(page.id(), page.title()));
    }

    public static HelpLibrary load() throws IOException {
        try (var input = HelpLibrary.class.getResourceAsStream(ROOT + "index.json")) {
            if (input == null) throw new IOException("The help index is missing");
            return new HelpLibrary(new ObjectMapper().readValue(input, Index.class));
        }
    }

    public List<Section> sections() { return index.sections(); }

    public List<License> licenses() { return index.licenses(); }

    /** The topic that describes a surface of the application. */
    public Optional<String> topicFor(String surface) {
        return index.sections().stream().flatMap(section -> section.topics().stream())
                .filter(topic -> topic.surfaces().contains(surface)).map(Topic::id).findFirst();
    }

    /** The title of a topic or page. */
    public Optional<String> title(String id) { return Optional.ofNullable(titles.get(id)); }

    /** The baked page, with its menu and shortcut placeholders unresolved. */
    public String html(String id) throws IOException {
        if (!titles.containsKey(id)) throw new IOException("Unknown help topic");
        try (var input = HelpLibrary.class.getResourceAsStream(ROOT + id + ".html")) {
            if (input == null) throw new IOException("The help topic is missing");
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The address that image references in a page are relative to. */
    public URL base() { return HelpLibrary.class.getResource(ROOT + "index.json"); }

    /** One bitmap of an image such as {@code img/forwarding-rule.png}, or null when it does not exist. */
    public URL image(String source, int scale) {
        return HelpLibrary.class.getResource(ROOT + source.replaceFirst("\\.png$", "-" + scale + ".png"));
    }

    /** Topics that contain every word of the query, best match first. */
    public List<Topic> search(String query) {
        var words = List.of(query.strip().toLowerCase(Locale.ROOT).split("\\s+"));
        if (words.getFirst().isEmpty()) return List.of();
        record Match(Topic topic, int score) {}
        return index.sections().stream().flatMap(section -> section.topics().stream())
                .map(topic -> new Match(topic, score(topic, words))).filter(match -> match.score() > 0)
                .sorted((first, second) -> Integer.compare(second.score(), first.score()))
                .map(Match::topic).toList();
    }

    private static int score(Topic topic, List<String> words) {
        int total = 0;
        for (String word : words) {
            int score = contains(List.of(topic.title()), word) ? 1000 : contains(topic.keywords(), word) ? 100
                    : contains(topic.headings(), word) ? 10 : contains(List.of(topic.text()), word) ? 1 : 0;
            if (score == 0) return 0;
            total += score;
        }
        return total;
    }

    private static boolean contains(List<String> texts, String word) {
        return texts.stream().anyMatch(text -> text.toLowerCase(Locale.ROOT).contains(word));
    }
}
