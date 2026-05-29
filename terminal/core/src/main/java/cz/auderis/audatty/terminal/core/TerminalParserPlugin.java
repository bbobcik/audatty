package cz.auderis.audatty.terminal.core;

public interface TerminalParserPlugin {

    String id();

    String displayName();

    TerminalStreamParser createParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener);

}
