package cz.auderis.audatty.app.gui.help;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.auderis.audatty.app.gui.shell.MainMenuFactory;
import cz.auderis.audatty.app.gui.shell.MainWindowActionSet;
import cz.auderis.audatty.app.gui.shell.MenuCommands;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.swing.AbstractAction;
import javax.swing.Action;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import java.awt.event.ActionEvent;
import java.io.IOException;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every menu command, settings page and window has a help topic or a stated reason to have none.
 * The catalog binds surface ids to topics, and this test compares it with the application.
 */
class HelpCoverageTest {
    private static final Path SOURCES = Path.of("src/main/java/cz/auderis/audatty/app");
    private static final Pattern WINDOW = Pattern.compile("new JDialog|extends JDialog|extends JFrame|new JFrame|new JOptionPane\\(");
    private static final Pattern SURFACE_CALL = Pattern.compile("HelpSurfaces\\.(?:mark|page|attach|withHelp|row)\\(");
    private static final Pattern LITERAL = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");
    private static final Pattern REFERENCE = Pattern.compile("\\{(?:menu|key):([a-zA-Z0-9.-]+)}");

    private static final Map<String, String> surfaceTopics = new LinkedHashMap<>();
    private static final List<String> duplicates = new ArrayList<>();
    private static JsonNode catalog;

    @BeforeAll
    static void readCatalog() throws IOException {
        catalog = new ObjectMapper().readTree(Path.of("src/main/help/en/catalog.json").toFile());
        for (var section : catalog.path("sections")) {
            for (var topic : section.path("topics")) {
                for (var surface : topic.path("surfaces")) {
                    if (surfaceTopics.put(surface.asText(), topic.path("id").asText()) != null) duplicates.add(surface.asText());
                }
            }
        }
    }

    private static Set<String> exempt() {
        var ids = new TreeSet<String>();
        catalog.path("exempt").fieldNames().forEachRemaining(ids::add);
        return ids;
    }

    @Test
    void bindsEachSurfaceToOneTopic() {
        assertThat(duplicates).isEmpty();
        assertThat(exempt()).doesNotContainAnyElementsOf(surfaceTopics.keySet());
        catalog.path("exempt").forEach(reason -> assertThat(reason.asText()).isNotBlank());
    }

    @Test
    void describesEveryMenuCommand() {
        var commands = new ArrayList<String>();
        var unnamed = new ArrayList<String>();
        JMenuBar bar = menuBar();
        for (int index = 0; index < bar.getMenuCount(); index++) collect(bar.getMenu(index), commands, unnamed);

        assertThat(unnamed).as("Menu items without a command id").isEmpty();
        assertThat(commands).as("Commands that need a topic or an exemption in catalog.json")
                .allMatch(id -> surfaceTopics.containsKey(id) || exempt().contains(id), "covered");
    }

    @Test
    void describesEveryMarkedPartAndSettingsPage() throws IOException {
        var marked = new TreeSet<String>();
        for (Path file : sources()) marked.addAll(surfaces(Files.readString(file)));
        var contributions = Pattern.compile("contribution\\(\"((?:virtual-)?(?:group|server)\\.[a-z-]+)\"")
                .matcher(Files.readString(SOURCES.resolve("config/AppConfigurationTabModule.java")));
        while (contributions.find()) marked.add(contributions.group(1));

        assertThat(marked).hasSizeGreaterThan(60)
                .as("Surfaces that need a topic or an exemption in catalog.json")
                .allMatch(id -> surfaceTopics.containsKey(id) || exempt().contains(id), "covered");
    }

    @Test
    void marksEveryWindow() throws IOException {
        var unmarked = new TreeSet<String>();
        for (Path file : sources()) {
            String name = file.getFileName().toString().replace(".java", "");
            String text = Files.readString(file);
            boolean window = WINDOW.matcher(text).find() || name.endsWith("Dialog") || name.endsWith("Window") || name.endsWith("Wizard");
            if (window && !SURFACE_CALL.matcher(text).find() && !exempt().contains(name)) unmarked.add(name);
        }

        assertThat(unmarked).as("Windows that need a HelpSurfaces call or an exemption in catalog.json").isEmpty();
    }

    @Test
    void bindsNoSurfaceThatTheApplicationLacks() throws IOException {
        var known = new TreeSet<String>();
        JMenuBar bar = menuBar();
        for (int index = 0; index < bar.getMenuCount(); index++) collect(bar.getMenu(index), known, new ArrayList<>());
        for (Path file : sources()) {
            var literals = LITERAL.matcher(Files.readString(file));
            while (literals.find()) known.add(literals.group(1));
        }

        // An error message asks for the topic of its reason code, which the application adds to this prefix.
        assertThat(known).containsAll(surfaceTopics.keySet().stream().map(surface -> surface.replaceFirst("^problem\\.", "")).toList());
    }

    @Test
    void describesEveryKindOfConnectionFailure() throws IOException {
        var kinds = Pattern.compile("\"(failure\\.[a-z-]+)\"").matcher(Files.readString(SOURCES.resolve("diagnostics/UserDiagnostic.java")))
                .results().map(match -> match.group(1)).toList();

        assertThat(kinds).hasSizeGreaterThan(5).allMatch(surfaceTopics::containsKey, "covered");
    }

    @Test
    void refersOnlyToExistingCommands() throws IOException {
        var commands = new ArrayList<String>();
        JMenuBar bar = menuBar();
        for (int index = 0; index < bar.getMenuCount(); index++) collect(bar.getMenu(index), commands, new ArrayList<>());

        try (var topics = Files.list(Path.of("src/main/help/en"))) {
            for (Path topic : topics.filter(file -> file.toString().endsWith(".md")).toList()) {
                var references = REFERENCE.matcher(Files.readString(topic));
                while (references.find()) assertThat(commands).as(topic.getFileName().toString()).contains(references.group(1));
            }
        }
    }

    private static List<Path> sources() throws IOException {
        try (var files = Files.walk(SOURCES)) {
            return files.filter(file -> file.toString().endsWith(".java") && !file.endsWith("HelpSurfaces.java")).sorted().toList();
        }
    }

    /** The surface id is the last string literal of each help surface call. */
    private static List<String> surfaces(String source) {
        var found = new ArrayList<String>();
        var calls = SURFACE_CALL.matcher(source);
        while (calls.find()) {
            int depth = 1;
            int end = calls.end();
            for (boolean quoted = false; end < source.length() && depth > 0; end++) {
                char next = source.charAt(end);
                if (next == '\\') end++;
                else if (next == '"') quoted = !quoted;
                else if (!quoted && next == '(') depth++;
                else if (!quoted && next == ')') depth--;
            }
            var literals = LITERAL.matcher(source.substring(calls.end(), end));
            String last = null;
            while (literals.find()) last = literals.group(1);
            if (last != null) found.add(last);
        }
        return found;
    }

    private static void collect(JMenu menu, java.util.Collection<String> ids, List<String> unnamed) {
        for (var component : menu.getMenuComponents()) {
            if (!(component instanceof JMenuItem item)) continue;
            MenuCommands.id(item).ifPresentOrElse(ids::add, () -> unnamed.add(menu.getText() + " > " + item.getText()));
            // The selection submenu is built from the terminal's own actions, so its entries share the submenu's topic.
            if (item instanceof JMenu submenu && !MenuCommands.id(item).orElse("").equals("terminal.selection")) collect(submenu, ids, unnamed);
        }
    }

    /** The real menu structure with placeholder actions. */
    private static JMenuBar menuBar() {
        var create = Arrays.stream(MainMenuFactory.class.getMethods()).filter(method -> method.getName().equals("create")).findFirst().orElseThrow();
        var arguments = Arrays.stream(create.getParameterTypes()).map(HelpCoverageTest::fake).toArray();
        try {
            return (JMenuBar) create.invoke(new MainMenuFactory(), arguments);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static Object fake(Class<?> type) {
        if (type == Action.class) return action();
        if (type == JMenu.class) return new JMenu("Selection");
        if (type == List.class) return List.of(action(), action(), action());
        if (type.isRecord()) {
            var components = type.getRecordComponents();
            try {
                return type.getDeclaredConstructor(Arrays.stream(components).map(RecordComponent::getType).toArray(Class[]::new))
                        .newInstance(Arrays.stream(components).map(component -> fake(component.getType())).toArray());
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }
        throw new AssertionError("Add a placeholder for " + type + " used by " + MainMenuFactory.class.getSimpleName()
                + " and " + MainWindowActionSet.class.getSimpleName());
    }

    private static Action action() {
        return new AbstractAction("Command") {
            private static final long serialVersionUID = 1L;
            @Override public void actionPerformed(ActionEvent event) { }
        };
    }
}
