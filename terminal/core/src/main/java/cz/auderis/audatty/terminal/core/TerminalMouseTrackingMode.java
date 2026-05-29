package cz.auderis.audatty.terminal.core;

/**
 * Xterm-compatible mouse tracking mode currently requested by the remote application.
 */
public enum TerminalMouseTrackingMode {

    /**
     * Mouse reporting is disabled and mouse gestures are handled locally.
     */
    NONE,

    /**
     * Report button press and release events.
     */
    NORMAL,

    /**
     * Report button events and pointer motion while a button is pressed.
     */
    BUTTON_EVENT,

    /**
     * Report button events and all pointer motion.
     */
    ANY_EVENT
}
