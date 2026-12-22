package cz.auderis.audatty.app.help.baker;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Checks the third-party license list against the shipped modules and bakes it with its texts. */
final class LicenseBaker {
    private static final int TEXT_COLUMNS = 84;

    private record Text(String title, Path file) {}

    private final Path file;
    private final JsonNode components;
    private final Map<String, Text> texts = new LinkedHashMap<>();

    LicenseBaker(Path sources, Set<String> shippedModules) throws IOException {
        file = sources.resolve("licenses.json");
        var list = HelpBaker.JSON.readTree(Files.readString(file));
        components = list.path("components");
        for (var text : list.path("texts")) {
            String id = text.path("id").asText();
            Path source = sources.resolve(text.path("file").asText());
            if (!id.matches("[a-z0-9.-]+") || text.path("title").asText().isBlank() || !Files.isRegularFile(source)) {
                throw new HelpSourceException(file, line(id), "Give the license text \"" + id + "\" an id, a title and an existing file.");
            }
            texts.put(id, new Text(text.path("title").asText(), source));
        }
        checkComponents(shippedModules);
    }

    private void checkComponents(Set<String> shippedModules) throws IOException {
        var missing = new TreeSet<>(shippedModules);
        var unused = new TreeSet<>(texts.keySet());
        for (var component : components) {
            String name = component.path("name").asText();
            String license = component.path("license").asText();
            if (name.isBlank() || license.isBlank()) {
                throw new HelpSourceException(file, line(name), "Give each component a name and a license.");
            }
            if (component.path("texts").isEmpty() && !license.equals("Public domain")) {
                throw new HelpSourceException(file, line(name), "Give " + name + " its license text.");
            }
            for (var text : component.path("texts")) {
                if (!texts.containsKey(text.asText())) {
                    throw new HelpSourceException(file, line(name), name + " refers to the unknown license text \"" + text.asText() + "\".");
                }
                unused.remove(text.asText());
            }
            for (var artifact : component.path("artifacts")) {
                if (!missing.remove(artifact.asText())) {
                    throw new HelpSourceException(file, line(artifact.asText()),
                            "Audatty does not ship " + artifact.asText() + ", or it is listed twice.");
                }
            }
        }
        if (!missing.isEmpty()) {
            throw new HelpSourceException(file, 1, "Add the shipped modules " + String.join(", ", missing) + " with their licenses.");
        }
        if (!unused.isEmpty()) {
            throw new HelpSourceException(file, 1, "No component uses the license texts " + String.join(", ", unused) + ".");
        }
    }

    private int line(String value) throws IOException {
        return HelpBaker.lineOf(file, "\"" + value + "\"");
    }

    /** The table that replaces {@code {licenses}}. */
    String table() {
        var html = new StringBuilder("<table border=\"0\" cellspacing=\"0\" cellpadding=\"6\">\n"
                + "<tr><th>Component</th><th>License</th><th>Text</th></tr>\n");
        for (var component : components) {
            html.append("<tr><td><strong>").append(escape(component.path("name").asText())).append("</strong>");
            String copyright = component.path("copyright").asText();
            if (!copyright.isBlank()) html.append("<br>").append(escape(copyright));
            html.append("</td><td>").append(escape(component.path("license").asText())).append("</td><td>");
            String separator = "";
            for (var id : component.path("texts")) {
                html.append(separator).append("<a href=\"help:").append(page(id.asText())).append("\">")
                        .append(escape(texts.get(id.asText()).title())).append("</a>");
                separator = "<br>";
            }
            html.append("</td></tr>\n");
        }
        return html.append("</table>\n").toString();
    }

    /** Writes one page for each license text, and lists the pages and components in the index. */
    void write(Path target, ObjectNode index) throws IOException {
        var pages = index.putArray("pages");
        for (var text : texts.entrySet()) {
            String title = text.getValue().title();
            pages.addObject().put("id", page(text.getKey())).put("title", title);
            Files.writeString(target.resolve(page(text.getKey()) + ".html"), "<html><body>\n<h1>" + escape(title) + "</h1>\n<pre>"
                    + escape(wrap(Files.readString(text.getValue().file()))) + "</pre>\n</body></html>\n", StandardCharsets.UTF_8);
        }
        var licenses = index.putArray("licenses");
        for (var component : components) {
            licenses.addObject().put("name", component.path("name").asText()).put("license", component.path("license").asText());
        }
    }

    private static String page(String text) { return "license." + text; }

    /** Some license files hold a paragraph in one line, which would not wrap in preformatted text. */
    private static String wrap(String text) {
        var result = new StringBuilder();
        for (String line : text.lines().toList()) {
            String rest = line;
            while (rest.length() > TEXT_COLUMNS) {
                int space = rest.lastIndexOf(' ', TEXT_COLUMNS);
                if (space <= 0 || rest.substring(0, space).isBlank()) break;
                result.append(rest, 0, space).append('\n');
                rest = rest.substring(space + 1);
            }
            result.append(rest).append('\n');
        }
        return result.toString();
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
