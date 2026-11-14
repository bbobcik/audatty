package cz.auderis.audatty.terminal.core;

/**
 * Built-in parser plugin that creates the terminal core's VT/xterm-compatible
 * parser.
 * <p>
 * Keeping the default parser behind the {@link TerminalParserPlugin} contract
 * lets application assembly and tests select parser implementations without
 * making Swing or app modules construct parser internals directly.
 */

public final class DefaultTerminalParserPlugin implements TerminalParserPlugin {

    public static final String ID = "vt-xterm";

    /**
     * {@inheritDoc}
     */
    @Override
    public String id() {
        return ID;
    }

    @Override
    public String displayName() {
        return "VT/xterm compatible";
    }

    @Override
    public TerminalStreamParser createParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener,
            TerminalOperationListener operationListener
    ) {
        return new TerminalParser(screen, options, semanticEventListener, operationListener);
    }

    @Override
    public TerminalStreamParser createParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener,
            TerminalOperationListener operationListener,
            TerminalHostResponder hostResponder
    ) {
        return new TerminalParser(screen, options, semanticEventListener, operationListener, hostResponder);
    }

}
