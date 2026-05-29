package cz.auderis.audatty.terminal.core;

public enum TerminalSemanticEventType {

    PARSER_LIMIT_EXCEEDED,
    UNSUPPORTED_STRING_CONTROL,
    CURRENT_DIRECTORY,
    SHELL_INTEGRATION_MARKER,
    TERMINAL_MODE_CHANGED,
    CURSOR_SHAPE_CHANGED

}
