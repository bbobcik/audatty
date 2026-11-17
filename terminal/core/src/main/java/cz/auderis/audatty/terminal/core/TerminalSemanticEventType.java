package cz.auderis.audatty.terminal.core;

/**
 * Enumerates terminal semantic event type values used by terminal core behavior.
 */

public enum TerminalSemanticEventType {

    PARSER_LIMIT_EXCEEDED,
    UNSUPPORTED_STRING_CONTROL,
    CURRENT_DIRECTORY,
    SHELL_INTEGRATION_MARKER,
    SHELL_TIMEOUT,
    HYPERLINK,
    CLIPBOARD_REQUEST,
    TERMINAL_MODE_CHANGED,
    CURSOR_SHAPE_CHANGED,
    TITLE_CHANGED,
    NOTIFICATION_REQUEST,
    BELL

}
