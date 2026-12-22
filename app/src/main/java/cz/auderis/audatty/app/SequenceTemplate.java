package cz.auderis.audatty.app;

import cz.auderis.audatty.app.ProcedureParameters.Parameter;
import cz.auderis.audatty.app.snippets.SnippetExpressions;
import cz.auderis.audatty.app.snippets.SnippetFailure;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** One parsed sequence. Parameters inside a variable expression are plain text. */
final class SequenceTemplate {
    private static final Pattern TOKEN = Pattern.compile("\\\\?@@\\{|\\$\\{(text|integer|word):([A-Za-z][A-Za-z0-9_]{0,31})}");
    private static final int MAX_TEMPLATE = 16_384;
    private static final int MAX_PARAMETERS = 16;

    private sealed interface Part {}
    private record Literal(String text) implements Part {}
    private record Question(Parameter parameter) implements Part {}
    /** The text between the braces; null when the closing braces are missing. */
    private record Expression(String body) implements Part {}

    private final List<Part> parts;
    private final List<Parameter> parameters;

    private SequenceTemplate(List<Part> parts, List<Parameter> parameters) {
        this.parts = List.copyOf(parts);
        this.parameters = List.copyOf(parameters);
    }

    static SequenceTemplate parse(String text) {
        if (text.length() > MAX_TEMPLATE) {
            throw new IllegalArgumentException("The procedure is too long.");
        }
        var parts = new ArrayList<Part>();
        var byName = new LinkedHashMap<String, Parameter>();
        var tokens = TOKEN.matcher(text);
        int cursor = 0;
        while (tokens.find(cursor)) {
            parts.add(new Literal(text.substring(cursor, tokens.start())));
            cursor = tokens.end();
            if (tokens.group(1) != null) {
                var parameter = new Parameter(tokens.group(1), tokens.group(2));
                var previous = byName.putIfAbsent(parameter.name(), parameter);
                if (previous != null && !previous.equals(parameter) || byName.size() > MAX_PARAMETERS) {
                    throw new IllegalArgumentException("Use at most 16 parameters and give each only one type.");
                }
                parts.add(new Question(parameter));
            } else if (tokens.group().startsWith("\\")) {
                parts.add(new Literal("@@{"));
            } else {
                int end = text.indexOf("}@@", cursor);
                parts.add(new Expression(end < 0 ? null : text.substring(cursor, end)));
                cursor = end < 0 ? text.length() : end + 3;
            }
        }
        parts.add(new Literal(text.substring(cursor)));
        return new SequenceTemplate(parts, List.copyOf(byName.values()));
    }

    List<Parameter> parameters() { return parameters; }

    boolean hasExpressions() { return parts.stream().anyMatch(Expression.class::isInstance); }

    /** Fails before anything is asked when an expression cannot be expanded. */
    void checkVariables(Map<String, String> variables, Set<String> builtIns) throws SnippetFailure {
        for (var part : parts) {
            if (part instanceof Expression expression) expand(expression, variables, builtIns);
        }
    }

    /** Replaces variables and parameters in one pass, so no inserted value is expanded again. */
    String expand(Map<String, String> typed, Map<String, String> variables, Set<String> builtIns)
            throws SnippetFailure {
        var result = new StringBuilder();
        for (var part : parts) {
            result.append(switch (part) {
                case Literal literal -> literal.text();
                case Question question -> ProcedureParameters
                        .argument(question.parameter().type(), typed.get(question.parameter().name()))
                        .orElseThrow(() -> new IllegalArgumentException("A value did not match its parameter type."));
                case Expression expression -> expand(expression, variables, builtIns);
            });
        }
        return result.toString();
    }

    private static String expand(Expression expression, Map<String, String> variables, Set<String> builtIns)
            throws SnippetFailure {
        if (expression.body() == null) {
            throw new SnippetFailure("INVALID_SNIPPET_EXPRESSION", null, 0,
                    "Close the variable expression with }@@, or write \\@@{ to send it as text.");
        }
        return SnippetExpressions.expandForSequence(expression.body(), variables, builtIns);
    }
}
