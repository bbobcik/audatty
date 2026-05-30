package cz.auderis.audatty.terminal.core.paste;

/**
 * Enumerates paste inspection action values used by terminal paste inspection behavior.
 */

public enum PasteInspectionAction {

    CANCEL,
    PASTE_AS_IS,
    STRIP_FINAL_NEWLINE,
    PASTE_LINE_BY_LINE,
    OPEN_IN_COMMAND_EDITOR

}
