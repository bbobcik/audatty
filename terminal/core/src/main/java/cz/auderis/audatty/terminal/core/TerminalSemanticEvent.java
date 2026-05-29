package cz.auderis.audatty.terminal.core;

import java.util.Map;

public record TerminalSemanticEvent(
        TerminalSemanticEventType type,
        TerminalStringControlKind stringControlKind,
        int payloadBytes,
        String message,
        Map<String, String> attributes) {

    public TerminalSemanticEvent {
        if (type == null) {
            throw new IllegalArgumentException("Semantic event type must be specified");
        }
        if (message == null) {
            message = "";
        }
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

    public TerminalSemanticEvent(
            TerminalSemanticEventType type,
            TerminalStringControlKind stringControlKind,
            int payloadBytes,
            String message) {
        this(type, stringControlKind, payloadBytes, message, Map.of());
    }

    public static TerminalSemanticEvent parserLimitExceeded(TerminalStringControlKind kind, int payloadBytes) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.PARSER_LIMIT_EXCEEDED,
                kind,
                payloadBytes,
                "String-control payload exceeded parser limit",
                Map.of());
    }

    public static TerminalSemanticEvent unsupportedStringControl(TerminalStringControlKind kind, int payloadBytes) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.UNSUPPORTED_STRING_CONTROL,
                kind,
                payloadBytes,
                "Unsupported string-control payload ignored",
                Map.of());
    }

    public static TerminalSemanticEvent currentDirectory(int payloadBytes, String uri, String host, String path) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.CURRENT_DIRECTORY,
                TerminalStringControlKind.OSC,
                payloadBytes,
                "OSC 7 current-directory announcement",
                Map.of(
                        "uri", uri,
                        "host", host == null ? "" : host,
                        "path", path == null ? "" : path));
    }

    public static TerminalSemanticEvent shellIntegrationMarker(
            int payloadBytes,
            String marker,
            String parameters) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.SHELL_INTEGRATION_MARKER,
                TerminalStringControlKind.OSC,
                payloadBytes,
                "OSC 133 shell-integration marker",
                Map.of(
                        "marker", marker,
                        "parameters", parameters == null ? "" : parameters));
    }

}
