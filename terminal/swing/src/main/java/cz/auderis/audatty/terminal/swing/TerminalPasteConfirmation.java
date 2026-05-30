package cz.auderis.audatty.terminal.swing;

/**
 * Defines the contract for terminal paste confirmation integrations in Swing terminal code.
 */

@FunctionalInterface
public interface TerminalPasteConfirmation {

    boolean confirmMultilinePaste(String text);
}
