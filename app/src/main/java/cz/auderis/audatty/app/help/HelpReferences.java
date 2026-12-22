package cz.auderis.audatty.app.help;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Menu paths and shortcuts of the running application, which baked topics refer to by command id. */
public interface HelpReferences {
    Pattern PLACEHOLDER = Pattern.compile("\\{(menu|key):([a-zA-Z0-9.-]+)}");

    /** The labels from the menu to the command. */
    Optional<List<String>> menuPath(String command);

    Optional<String> shortcut(String command);

    /** Shortcut and command name pairs, grouped by menu. */
    Map<String, List<Map.Entry<String, String>>> shortcuts();

    /** Fills in the placeholders of a baked page. {@code unknown} receives each command that has no menu entry or shortcut. */
    default String resolve(String html, Consumer<String> unknown) {
        String resolved = PLACEHOLDER.matcher(html).replaceAll(match -> {
            String command = match.group(2);
            var text = match.group(1).equals("menu")
                    ? menuPath(command).map(path -> "<strong>" + escape(String.join(" → ", path)) + "</strong>")
                    : shortcut(command).map(keys -> "<strong>" + escape(keys) + "</strong>");
            if (text.isEmpty()) unknown.accept(command);
            return Matcher.quoteReplacement(text.orElse("<em>(not available)</em>"));
        });
        return resolved.replace("<p>{shortcuts}</p>", shortcutTable());
    }

    private String shortcutTable() {
        var html = new StringBuilder();
        shortcuts().forEach((group, entries) -> {
            html.append("<h2>").append(escape(group)).append("</h2>\n<table border=\"0\" cellspacing=\"0\" cellpadding=\"6\">\n"
                    + "<tr><th>Keys</th><th>Command</th></tr>\n");
            for (var entry : entries) {
                html.append("<tr><td>").append(escape(entry.getKey())).append("</td><td>").append(escape(entry.getValue()))
                        .append("</td></tr>\n");
            }
            html.append("</table>\n");
        });
        return html.toString();
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
