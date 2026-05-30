package cz.auderis.audatty.terminal.core;

/**
 * Defines the contract for terminal semantic event listener integrations in terminal core code.
 */

@FunctionalInterface
public interface TerminalSemanticEventListener {

    TerminalSemanticEventListener IGNORE = event -> {
    };

    void onTerminalSemanticEvent(TerminalSemanticEvent event);

}
