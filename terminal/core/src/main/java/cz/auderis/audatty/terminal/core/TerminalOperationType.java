package cz.auderis.audatty.terminal.core;

public enum TerminalOperationType {
    PRINT_TEXT,
    CONTROL,
    CURSOR_MOVE,
    CURSOR_POSITION,
    ERASE_DISPLAY,
    ERASE_LINE,
    ERASE_CHARACTERS,
    INSERT_CHARACTERS,
    DELETE_CHARACTERS,
    INSERT_LINES,
    DELETE_LINES,
    SCROLL,
    SCROLL_REGION,
    MODE,
    STYLE,
    CURSOR_SHAPE,
    SAVE_CURSOR,
    RESTORE_CURSOR
}
