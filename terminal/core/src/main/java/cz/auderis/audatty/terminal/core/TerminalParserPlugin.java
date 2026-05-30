package cz.auderis.audatty.terminal.core;

/**
 * Factory and descriptor for a terminal protocol parser variant.
 *
 * <p>Plug-ins normalize remote byte streams into Audatty terminal state,
 * semantic events, and operation events without depending on Swing or SSH.</p>
 */
public interface TerminalParserPlugin {

    String id();

    String displayName();

    default TerminalStreamParser createParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener
    ) {
        return createParser(screen, options, semanticEventListener, TerminalOperationListener.IGNORE);
    }

    TerminalStreamParser createParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener,
            TerminalOperationListener operationListener
    );

}
