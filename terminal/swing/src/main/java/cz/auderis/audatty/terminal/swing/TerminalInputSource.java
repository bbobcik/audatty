package cz.auderis.audatty.terminal.swing;

/**
 * Identifies the local UI origin of terminal input bytes.
 */
public enum TerminalInputSource {
    KEYBOARD,
    MOUSE,
    OTHER,
    /**
     * Automatic reply to a terminal query (device attributes, cursor position,
     * mode or color report); not user input.
     */
    TERMINAL_REPLY
}
