package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.PortForwardingKind;
import cz.auderis.audatty.settings.PortForwardingRule;

import java.util.ArrayList;
import java.util.List;

/**
 * Converts saved-server port-forwarding rules to and from the compact line
 * syntax used by the initial configuration UI.
 */
public final class PortForwardingRuleLineCodec {

    private PortForwardingRuleLineCodec() {
    }

    /**
     * Coordinates the format helper behavior for the surrounding workflow.
     */
    public static String format(List<PortForwardingRule> rules) {
        if (rules == null || rules.isEmpty()) {
            return "";
        }
        List<String> lines = new ArrayList<>(rules.size());
        for (PortForwardingRule rule : rules) {
            String enabled = rule.enabled() ? "ENABLED" : "DISABLED";
            if (rule.kind() == PortForwardingKind.DYNAMIC) {
                lines.add(String.join(
                        " ",
                        rule.kind()
                            .name(),
                        enabled,
                        rule.name(),
                        rule.bindHost(),
                        Integer.toString(rule.bindPort())));
            } else {
                lines.add(String.join(
                        " ",
                        rule.kind()
                            .name(),
                        enabled,
                        rule.name(),
                        rule.bindHost(),
                        Integer.toString(rule.bindPort()),
                        rule.targetHost(),
                        Integer.toString(rule.targetPort())));
            }
        }
        return String.join(System.lineSeparator(), lines);
    }

    /**
     * Parses the parse value from user or protocol input.
     */
    public static List<PortForwardingRule> parse(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<PortForwardingRule> rules = new ArrayList<>();
        String[] lines = text.split("\\R");
        for (int lineNumber = 0; lineNumber < lines.length; lineNumber++) {
            String line = lines[lineNumber].trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            rules.add(parseLine(line, lineNumber + 1));
        }
        return List.copyOf(rules);
    }

    /**
     * Parses the parse line value from user or protocol input.
     */
    private static PortForwardingRule parseLine(String line, int lineNumber) {
        String[] tokens = line.split("\\s+");
        PortForwardingKind kind = parseKind(tokens, lineNumber);
        TokenCursor cursor = readOptionalEnabled(tokens);
        if (kind == PortForwardingKind.DYNAMIC) {
            if (tokens.length != cursor.index() + 3) {
                throw new IllegalArgumentException("Forwarding line " + lineNumber + " must have 4 fields for DYNAMIC rules, or 5 fields when enabled state is present");
            }
            return new PortForwardingRule("", tokens[cursor.index()], kind, cursor.enabled(), tokens[cursor.index() + 1], parsePort(tokens[cursor.index() + 2], lineNumber), "", 0);
        }
        if (tokens.length != cursor.index() + 5) {
            throw new IllegalArgumentException("Forwarding line " + lineNumber + " must have 6 fields for LOCAL or REMOTE rules, or 7 fields when enabled state is present");
        }
        return new PortForwardingRule(
                "",
                tokens[cursor.index()],
                kind,
                cursor.enabled(),
                tokens[cursor.index() + 1],
                parsePort(tokens[cursor.index() + 2], lineNumber),
                tokens[cursor.index() + 3],
                parsePort(tokens[cursor.index() + 4], lineNumber));
    }

    /**
     * Parses the parse kind value from user or protocol input.
     */
    private static PortForwardingKind parseKind(String[] tokens, int lineNumber) {
        if (tokens.length == 0) {
            throw new IllegalArgumentException("Forwarding line " + lineNumber + " is empty");
        }
        try {
            return PortForwardingKind.valueOf(tokens[0].toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Forwarding line " + lineNumber + " has unknown kind " + tokens[0], exception);
        }
    }

    /**
     * Reads the read optional enabled data from the current source.
     */
    private static TokenCursor readOptionalEnabled(String[] tokens) {
        if (tokens.length <= 1) {
            return new TokenCursor(1, true);
        }
        return switch (tokens[1].toUpperCase()) {
            case "ENABLED" -> new TokenCursor(2, true);
            case "DISABLED" -> new TokenCursor(2, false);
            default -> new TokenCursor(1, true);
        };
    }

    /**
     * Parses the parse port value from user or protocol input.
     */
    private static int parsePort(String token, int lineNumber) {
        try {
            return Integer.parseInt(token);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Forwarding line " + lineNumber + " contains a non-numeric port", exception);
        }
    }

    /**
     * Carries token cursor data across desktop application boundaries.
     */
    private record TokenCursor(int index, boolean enabled) {
    }

}
