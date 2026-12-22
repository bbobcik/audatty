package cz.auderis.audatty.app.snippets;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Renders Audatty's string expressions without evaluating shell code. */
public final class SnippetExpressions {
    static final String BUILT_IN_PREFIX = "audatty_";
    private static final Pattern NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern START = Pattern.compile("\\\\?@@\\{|@@([A-Z_]+)@@");
    private static final Pattern PRIVATE = Pattern.compile("@@([A-Z_]+)@@");

    private static final Set<String> OPERATORS = Set.of("", "?", ":?", "@U", "@L", "@u", "@Q");

    private SnippetExpressions() {}

    /** A raw result is inserted as written; every other result is quoted for the shell. */
    private record Expansion(String text, boolean raw) {}

    public static String render(String source, Path path, SnippetShell shell, Map<String, String> values,
                                Set<String> builtInNames, Map<String, String> privateFields) throws SnippetFailure {
        var output = new StringBuilder(source.length());
        var markers = START.matcher(source);
        int cursor = 0;
        while (markers.find(cursor)) {
            int start = markers.start();
            output.append(source, cursor, start);
            String privateName = markers.group(1);
            if (privateName != null) {
                output.append(privateFields.isEmpty() ? markers.group() : privateValue(privateName, privateFields, source, path, start));
                cursor = markers.end();
                continue;
            }
            int end = source.indexOf("}@@", markers.end());
            if (end < 0) throw invalid(source, path, start, "Close the variable expression with }@@.");
            cursor = end + 3;
            if (source.charAt(start) == '\\') {
                output.append(source, start + 1, cursor);
            } else {
                var expression = source.substring(markers.end(), end);
                var expansion = expand(expression, source, path, start, shell, values, builtInNames, false);
                output.append(expansion.raw() ? expansion.text() : shell.quote(expansion.text()));
            }
        }
        return output.append(source, cursor, source.length()).toString();
    }

    /**
     * One expression of an input sequence, quoted for a POSIX shell unless it is raw.
     * Unlike in a snippet, an unset variable without a default stops the expansion.
     */
    public static String expandForSequence(String expression, Map<String, String> values, Set<String> builtInNames)
            throws SnippetFailure {
        var expansion = expand(expression, expression, null, 0, SnippetShell.BASH, values, builtInNames, true);
        return expansion.raw() ? expansion.text() : SnippetShell.BASH.quote(expansion.text());
    }

    public static String renderPrivate(String source, Path path, Map<String, String> fields) throws SnippetFailure {
        var tokens = PRIVATE.matcher(source);
        var output = new StringBuilder(source.length());
        int cursor = 0;
        while (tokens.find()) {
            output.append(source, cursor, tokens.start()).append(privateValue(tokens.group(1), fields, source, path, tokens.start()));
            cursor = tokens.end();
        }
        return output.append(source, cursor, source.length()).toString();
    }

    static boolean validName(String name) { return NAME.matcher(name).matches(); }

    static boolean validValue(String value) {
        return value.codePoints().noneMatch(code -> Character.isISOControl(code) || code == 0x2028 || code == 0x2029);
    }

    private static Expansion expand(String expression, String source, Path path, int start, SnippetShell shell,
                                    Map<String, String> values, Set<String> builtInNames, boolean sequence)
            throws SnippetFailure {
        var key = NAME.matcher(expression);
        if (expression.contains("@@{") || !key.lookingAt() || !validValue(expression)) {
            throw invalid(source, path, start, "Use a variable name and a supported single-line operator.");
        }
        String name = key.group();
        String suffix = expression.substring(key.end());
        if (name.startsWith(BUILT_IN_PREFIX) && !builtInNames.contains(name)) {
            throw invalid(source, path, start, "Correct the unknown built-in variable " + displayName(name) + ".");
        }
        String value = values.get(name);
        String data = value == null ? "" : value;
        if (!validValue(data)) throw invalid(source, path, start, "Use a single-line value without control characters.");
        boolean empty = value == null || value.isEmpty();
        boolean raw = suffix.startsWith("@R");
        if (raw) {
            // Connection names, hosts and accounts can come from imported sources, so they stay data.
            if (name.startsWith(BUILT_IN_PREFIX)) {
                throw new SnippetFailure("RAW_BUILT_IN_VARIABLE", path, line(source, start),
                        "Remove @R from the built-in variable " + displayName(name) + " and review again.");
            }
            suffix = suffix.substring(2);
        }
        if (suffix.startsWith(":-")) return new Expansion(empty ? suffix.substring(2) : value, raw);
        if (suffix.startsWith("-")) return new Expansion(value == null ? suffix.substring(1) : value, raw);
        if (raw && !Set.of("", "?", ":?").contains(suffix)) {
            throw invalid(source, path, start, "Use only a default or required-value operator after @R.");
        }
        if (sequence && OPERATORS.contains(suffix) && (value == null || suffix.equals(":?") && empty)) {
            throw unsetInSequence(name);
        }
        // A raw value that silently disappears can change which command runs, so it must be set.
        if (((raw || suffix.equals("?")) && value == null) || (suffix.equals(":?") && empty)) {
            throw new SnippetFailure("REQUIRED_SNIPPET_VARIABLE", path, line(source, start),
                    "Set the required variable " + displayName(name) + " in the snippet's configuration and review again.");
        }
        return new Expansion(switch (suffix) {
            case "", "?", ":?" -> data;
            case "@U" -> data.toUpperCase(Locale.ROOT);
            case "@L" -> data.toLowerCase(Locale.ROOT);
            case "@u" -> upperFirst(data);
            case "@Q" -> value == null ? "" : shell.quote(data);
            default -> throw invalid(source, path, start, "Use a supported default, required-value, or transformation operator.");
        }, raw);
    }

    private static SnippetFailure unsetInSequence(String name) {
        String shown = displayName(name);
        String remedy = name.startsWith(BUILT_IN_PREFIX) ? shown + " has no value for this session. Give"
                : "Set " + shown + " on the connection, group or tag"
                        + (name.startsWith("platform_") ? ", give a tag of the connection a platform" : "") + ", or give";
        return new SnippetFailure("SEQUENCE_VARIABLE_UNSET", null, 0,
                remedy + " the sequence a default with @@{" + shown + ":-text}@@.");
    }

    private static String upperFirst(String value) {
        if (value.isEmpty()) return value;
        int end = value.offsetByCodePoints(0, 1);
        return value.substring(0, end).toUpperCase(Locale.ROOT) + value.substring(end);
    }

    private static String privateValue(String name, Map<String, String> fields, String source, Path path, int start)
            throws SnippetFailure {
        String value = fields.get(name);
        if (value == null) throw invalid(source, path, start, "Use a placeholder supported by the built-in renderer.");
        return value;
    }

    private static String displayName(String name) { return name.length() <= 64 ? name : name.substring(0, 64) + "…"; }

    private static SnippetFailure invalid(String source, Path path, int at, String recovery) {
        return new SnippetFailure("INVALID_SNIPPET_EXPRESSION", path, line(source, at), recovery);
    }

    private static int line(String source, int at) {
        int result = 1;
        for (int i = 0; i < at; i++) if (source.charAt(i) == '\n') result++;
        return result;
    }
}
