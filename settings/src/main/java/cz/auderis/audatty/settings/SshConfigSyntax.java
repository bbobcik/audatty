package cz.auderis.audatty.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Tokenizes OpenSSH keywords and values without interpreting directives. */
final class SshConfigSyntax {
    private static final Pattern DIRECTIVE = Pattern.compile("^([a-zA-Z][a-zA-Z0-9-]{0,63})(?:[ \\t]*=[ \\t]*|[ \\t]+|$)");

    private SshConfigSyntax() {}

    static Directive parse(String raw) {
        String line = raw.strip();
        if (line.isEmpty() || line.startsWith("#")) {
            return null;
        }
        Matcher separator = DIRECTIVE.matcher(line);
        if (!separator.find()) {
            return new Directive("configuration", List.of(), false);
        }
        String name = separator.group(1).toLowerCase(Locale.ROOT);
        var arguments = new ArrayList<String>();
        StringBuilder word = new StringBuilder();
        boolean quoted = false;
        boolean started = false;
        for (int i = separator.end(); i < line.length(); i++) {
            char character = line.charAt(i);
            if (character == '#' && !quoted) {
                break;
            }
            if (character == '\\' && i + 1 < line.length()) {
                char next = line.charAt(i + 1);
                if (next == '"' || next == '#' || Character.isWhitespace(next)) {
                    word.append(next);
                    i++;
                    started = true;
                    continue;
                }
            }
            if (character == '"') {
                quoted = !quoted;
                started = true;
            } else if (Character.isWhitespace(character) && !quoted) {
                if (started) {
                    arguments.add(word.toString());
                    word.setLength(0);
                    started = false;
                }
            } else {
                word.append(character);
                started = true;
            }
        }
        if (started) {
            arguments.add(word.toString());
        }
        return new Directive(name, List.copyOf(arguments), !quoted);
    }

    record Directive(String name, List<String> arguments, boolean valid) {}
}
