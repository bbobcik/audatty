package cz.auderis.audatty.terminal.core;

public interface TerminalOperationListener {

    TerminalOperationListener IGNORE = operation -> {
    };

    void onTerminalOperation(TerminalOperation operation);

}
