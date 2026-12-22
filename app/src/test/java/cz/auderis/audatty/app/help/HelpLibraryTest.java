package cz.auderis.audatty.app.help;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class HelpLibraryTest {
    private static final HelpLibrary LIBRARY = new HelpLibrary(new HelpLibrary.Index(List.of(new HelpLibrary.Section("s", "S", List.of(
            topic("text", "Alpha", List.of(), List.of(), "Copy a tunnel here"),
            topic("heading", "Beta", List.of(), List.of("Open a tunnel"), "Nothing"),
            topic("keyword", "Gamma", List.of("ssh tunnel", "known_hosts"), List.of(), "Nothing"),
            topic("title", "Tunnel list", List.of(), List.of(), "Copy")))),
            List.of(), List.of()));

    private static HelpLibrary.Topic topic(String id, String title, List<String> keywords, List<String> headings, String text) {
        return new HelpLibrary.Topic(id, title, "concept", keywords, List.of(), headings, text);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            TUNNEL       | title,keyword,heading,text
            tunnel copy  | title,text
            known_hosts  | keyword
            ' '          | ''
            absent       | ''
            tunnel zzz   | ''
            """)
    void ranksTitlesBeforeKeywordsHeadingsAndText(String query, String expected) {
        assertThat(String.join(",", LIBRARY.search(query).stream().map(HelpLibrary.Topic::id).toList())).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {menu:a.known}       | <strong>Tools → R&amp;D $1</strong>                                   | ''
            {key:a.known}        | <strong>Ctrl+K</strong>                                               | ''
            {menu:a.unknown}     | <em>(not available)</em>                                              | a.unknown
            <p>{shortcuts}</p>   | <h2>Tools</h2>                                                       | ''
            <code>{name}</code>  | <code>{name}</code>                                                   | ''
            """)
    void fillsInCommandReferences(String html, String expected, String reported) {
        var unknown = new ArrayList<String>();

        String resolved = new HelpReferences() {
            @Override public Optional<List<String>> menuPath(String command) {
                return command.equals("a.known") ? Optional.of(List.of("Tools", "R&D $1")) : Optional.empty();
            }
            @Override public Optional<String> shortcut(String command) { return Optional.of("Ctrl+K"); }
            @Override public Map<String, List<Map.Entry<String, String>>> shortcuts() {
                return Map.of("Tools", List.of(Map.entry("Ctrl+K", "Search")));
            }
        }.resolve(html, unknown::add);

        assertThat(resolved).startsWith(expected);
        assertThat(String.join(",", unknown)).isEqualTo(reported);
    }

    @org.junit.jupiter.api.Test
    void shipsEveryPageOfTheIndex() throws IOException {
        var library = HelpLibrary.load();

        assertThat(library.sections()).isNotEmpty();
        assertThat(library.licenses()).isNotEmpty();
        for (var section : library.sections()) {
            for (var topic : section.topics()) assertThat(library.html(topic.id())).contains("<h1>");
        }
    }
}
