package cz.auderis.audatty.terminal.core;

import java.util.Map;

/**
 * Structured semantic signal extracted from the terminal byte stream.
 *
 * <p>Events are advisory and bounded; sensitive payloads must be sanitized
 * before they are exposed through diagnostics, policy state, or MCP DTOs.</p>
 */
public record TerminalSemanticEvent(
        TerminalSemanticEventType type,
        TerminalStringControlKind stringControlKind,
        int payloadBytes,
        String message,
        Map<String, String> attributes) {

    public TerminalSemanticEvent(
            TerminalSemanticEventType type,
            TerminalStringControlKind stringControlKind,
            int payloadBytes,
            String message
    ) {
        this(type, stringControlKind, payloadBytes, message, Map.of());
    }

    public TerminalSemanticEvent {
        if (type == null) {
            throw new IllegalArgumentException("Semantic event type must be specified");
        }
        if (message == null) {
            message = "";
        }
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

    /**
     * Handles the parser limit exceeded operation.
     */
    public static TerminalSemanticEvent parserLimitExceeded(TerminalStringControlKind kind, int payloadBytes) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.PARSER_LIMIT_EXCEEDED,
                kind,
                payloadBytes,
                "String-control payload exceeded parser limit",
                Map.of());
    }

    /**
     * Handles the unsupported string control operation.
     */
    public static TerminalSemanticEvent unsupportedStringControl(TerminalStringControlKind kind, int payloadBytes) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.UNSUPPORTED_STRING_CONTROL,
                kind,
                payloadBytes,
                "Unsupported string-control payload ignored",
                Map.of());
    }

    /**
     * Reports an OSC 0, 1, or 2 title change.
     *
     * @param target {@code both}, {@code icon}, or {@code window}
     */
    public static TerminalSemanticEvent titleChanged(int payloadBytes, String target, String title) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.TITLE_CHANGED,
                TerminalStringControlKind.OSC,
                payloadBytes,
                "OSC title change",
                Map.of(
                        "target", target == null ? "" : target,
                        "title", title == null ? "" : title));
    }

    /**
     * Reports a BEL control received outside a string control.
     */
    public static TerminalSemanticEvent bell() {
        return new TerminalSemanticEvent(TerminalSemanticEventType.BELL, null, 0, "Bell", Map.of());
    }

    /**
     * Handles the current directory operation.
     */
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
            String parameters
    ) {
        return shellIntegrationMarker(payloadBytes, marker, parameters, Map.of());
    }

    static TerminalSemanticEvent shellIntegrationMarker(
            int payloadBytes, String marker, String parameters, Map<String, String> position
    ) {
        var attributes = new java.util.LinkedHashMap<>(position);
        attributes.put("marker", marker);
        attributes.put("parameters", parameters == null ? "" : parameters);
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.SHELL_INTEGRATION_MARKER,
                TerminalStringControlKind.OSC,
                payloadBytes,
                "OSC 133 shell-integration marker",
                attributes);
    }

    /**
     * Handles the hyperlink operation.
     */
    public static TerminalSemanticEvent hyperlink(int payloadBytes, String uri, String id, boolean active) {
        return hyperlink(payloadBytes, uri, id, active, -1, -1);
    }

    public static TerminalSemanticEvent hyperlink(
            int payloadBytes,
            String uri,
            String id,
            boolean active,
            int column,
            int row
    ) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.HYPERLINK,
                TerminalStringControlKind.OSC,
                payloadBytes,
                "OSC 8 hyperlink annotation",
                Map.of(
                        "uri", uri == null ? "" : uri,
                        "id", id == null ? "" : id,
                        "active", Boolean.toString(active),
                        "column", Integer.toString(column),
                        "row", Integer.toString(row)));
    }

    /**
     * Handles the clipboard request operation.
     */
    public static TerminalSemanticEvent clipboardRequest(int payloadBytes, String selection, int encodedBytes) {
        return clipboardRequest(payloadBytes, selection, encodedBytes, "");
    }

    public static TerminalSemanticEvent clipboardRequest(
            int payloadBytes,
            String selection,
            int encodedBytes,
            String encodedPayload
    ) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.CLIPBOARD_REQUEST,
                TerminalStringControlKind.OSC,
                payloadBytes,
                "OSC 52 clipboard request",
                Map.of(
                        "selection", selection == null ? "" : selection,
                        "encodedBytes", Integer.toString(Math.max(0, encodedBytes)),
                        "encodedPayload", encodedPayload == null ? "" : encodedPayload));
    }

    /**
     * Handles the terminal mode changed operation.
     */
    public static TerminalSemanticEvent terminalModeChanged(String mode, boolean enabled) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.TERMINAL_MODE_CHANGED,
                null,
                0,
                "Terminal mode changed",
                Map.of(
                        "mode", mode == null ? "" : mode,
                        "enabled", Boolean.toString(enabled)));
    }

    /**
     * Handles the cursor shape changed operation.
     */
    public static TerminalSemanticEvent cursorShapeChanged(String shape) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.CURSOR_SHAPE_CHANGED,
                null,
                0,
                "Cursor shape changed",
                Map.of("shape", shape == null ? "" : shape));
    }

}
