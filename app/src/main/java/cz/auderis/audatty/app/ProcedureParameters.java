package cz.auderis.audatty.app;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Resolves placeholders only from values explicitly entered for this invocation. */
final class ProcedureParameters {
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{(text|integer|word):([A-Za-z][A-Za-z0-9_]{0,31})}");
    private static final int MAX_TEMPLATE = 16_384;
    private static final int MAX_VALUE = 1024;
    private static final int MAX_PARAMETERS = 16;

    record Parameter(String type, String name) {
        String label() { return name + " (" + type + ")"; }
    }

    private ProcedureParameters() {}

    static List<Parameter> parameters(String template) {
        if (template.length() > MAX_TEMPLATE) {
            throw new IllegalArgumentException("The procedure is too long.");
        }
        var byName = new LinkedHashMap<String, Parameter>();
        Matcher matcher = PLACEHOLDER.matcher(template);
        while (matcher.find()) {
            Parameter value = new Parameter(matcher.group(1), matcher.group(2));
            Parameter previous = byName.putIfAbsent(value.name(), value);
            if ((previous != null && !previous.equals(value)) || byName.size() > MAX_PARAMETERS) {
                throw new IllegalArgumentException("Use at most 16 parameters and give each only one type.");
            }
        }
        return List.copyOf(byName.values());
    }

    static Optional<String> expand(String template, Map<String, String> values) {
        parameters(template);
        Matcher matcher = PLACEHOLDER.matcher(template);
        var result = new StringBuilder();
        while (matcher.find()) {
            String value = values.get(matcher.group(2));
            if (value == null || value.length() > MAX_VALUE || value.chars().anyMatch(Character::isISOControl)) {
                return Optional.empty();
            }
            Optional<String> argument = argument(matcher.group(1), value);
            if (argument.isEmpty()) {
                return Optional.empty();
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(argument.get()));
        }
        return Optional.of(matcher.appendTail(result).toString());
    }

    private static Optional<String> argument(String type, String value) {
        return switch (type) {
            case "text" -> Optional.of("'" + value.replace("'", "'\\''") + "'");
            case "integer" -> value.matches("-?[0-9]{1,9}") ? Optional.of(value) : Optional.empty();
            case "word" -> value.matches("[A-Za-z0-9_.-]+") ? Optional.of(value) : Optional.empty();
            default -> Optional.empty();
        };
    }
}
