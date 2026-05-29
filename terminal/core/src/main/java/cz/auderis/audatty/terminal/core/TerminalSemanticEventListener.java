package cz.auderis.audatty.terminal.core;

@FunctionalInterface
public interface TerminalSemanticEventListener {

    TerminalSemanticEventListener IGNORE = event -> {
    };

    void onTerminalSemanticEvent(TerminalSemanticEvent event);

}
