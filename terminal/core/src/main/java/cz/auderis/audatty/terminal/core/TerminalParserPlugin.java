package cz.auderis.audatty.terminal.core;

public interface TerminalParserPlugin {

    String id();

    String displayName();

    TerminalStreamParser createParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener,
            TerminalOperationListener operationListener);

    default TerminalStreamParser createParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener) {
        return createParser(screen, options, semanticEventListener, TerminalOperationListener.IGNORE);
    }

}
