package cz.auderis.audatty.terminal.core;

/**
 * Defines the contract for terminal operation listener integrations in terminal core code.
 */

public interface TerminalOperationListener {

    TerminalOperationListener IGNORE = operation -> {
    };

    void onTerminalOperation(TerminalOperation operation);

}
