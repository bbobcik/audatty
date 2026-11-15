package cz.auderis.audatty.terminal.swing;

/** Policy for direct device input to one live terminal. */
public enum TerminalInputMode {
    ENABLE_ALL(true, true),
    DISABLE_KEYBOARD(false, true),
    DISABLE_MOUSE(true, false),
    DISABLE_ALL(false, false);

    private final boolean keyboard;
    private final boolean mouse;

    TerminalInputMode(boolean keyboard, boolean mouse) {
        this.keyboard = keyboard;
        this.mouse = mouse;
    }

    public boolean keyboardAllowed() { return keyboard; }

    public boolean mouseAllowed() { return mouse; }

    boolean allowsPaste(TerminalInputSource source) {
        return switch (source) {
            case KEYBOARD -> keyboard;
            case MOUSE -> mouse;
            default -> keyboard && mouse;
        };
    }
}
