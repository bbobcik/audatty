package cz.auderis.audatty.terminal.core;

/**
 * Defines the contract for terminal stream parser integrations in terminal core code.
 */

public interface TerminalStreamParser {

    TerminalScreen screen();

    void accept(byte[] bytes);

}
