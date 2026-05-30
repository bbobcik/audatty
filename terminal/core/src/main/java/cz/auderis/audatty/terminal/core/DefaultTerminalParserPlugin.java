package cz.auderis.audatty.terminal.core;

/**
 * Provides default terminal parser plugin behavior for terminal core code.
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

}
