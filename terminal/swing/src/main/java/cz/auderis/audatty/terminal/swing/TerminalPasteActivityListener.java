package cz.auderis.audatty.terminal.swing;

/**
 * Defines the contract for terminal paste activity listener integrations in Swing terminal code.
 */

@FunctionalInterface
public interface TerminalPasteActivityListener {

    void onTerminalPasteActivity(TerminalPasteActivity activity);

}
