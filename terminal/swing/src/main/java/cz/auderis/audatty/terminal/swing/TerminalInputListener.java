package cz.auderis.audatty.terminal.swing;

/**
 * Defines the contract for terminal input listener integrations in Swing terminal code.
 */

@FunctionalInterface
public interface TerminalInputListener {

    void onInput(byte[] bytes);
}
