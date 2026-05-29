package cz.auderis.audatty.terminal.core;

public record TerminalSemanticEvent(
        TerminalSemanticEventType type,
        TerminalStringControlKind stringControlKind,
        int payloadBytes,
        String message) {

    public TerminalSemanticEvent {
        if (type == null) {
            throw new IllegalArgumentException("Semantic event type must be specified");
        }
        if (message == null) {
            message = "";
        }
    }

    public static TerminalSemanticEvent parserLimitExceeded(TerminalStringControlKind kind, int payloadBytes) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.PARSER_LIMIT_EXCEEDED,
                kind,
                payloadBytes,
                "String-control payload exceeded parser limit");
    }

    public static TerminalSemanticEvent unsupportedStringControl(TerminalStringControlKind kind, int payloadBytes) {
        return new TerminalSemanticEvent(
                TerminalSemanticEventType.UNSUPPORTED_STRING_CONTROL,
                kind,
                payloadBytes,
                "Unsupported string-control payload ignored");
    }

}
