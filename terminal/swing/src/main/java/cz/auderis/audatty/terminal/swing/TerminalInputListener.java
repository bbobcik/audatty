package cz.auderis.audatty.terminal.swing;

/**
 * Defines the contract for terminal input listener integrations in Swing terminal code.
 */

@FunctionalInterface
public interface TerminalInputListener {

    /**
     * Handles terminal input bytes when source classification is not needed.
     */
    void onInput(byte[] bytes);

    /**
     * Handles terminal input bytes with their local UI source.
     */
    default void onInput(TerminalInputSource source, byte[] bytes) {
        onInput(bytes);
    }

    /** Delivers input and reports whether it was accepted for delivery. */
    default boolean acceptInput(TerminalInputSource source, byte[] bytes) {
        onInput(source, bytes.clone());
        return true;
    }
}
