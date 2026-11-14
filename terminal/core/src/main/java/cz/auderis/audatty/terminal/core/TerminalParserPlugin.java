package cz.auderis.audatty.terminal.core;

/**
 * Factory and descriptor for a terminal protocol parser variant.
 *
 * <p>Plug-ins normalize remote byte streams into Audatty terminal state,
 * semantic events, and operation events without depending on Swing or SSH.</p>
 */
public interface TerminalParserPlugin {

    /**
     * Returns the stable configuration id for this parser implementation.
     *
     * @return parser plugin id
     */
    String id();

    /**
     * Returns a human-readable parser name for diagnostics or settings UI.
     *
     * @return display name
     */
    String displayName();

    /**
     * Creates a parser that emits semantic events and ignores operation replay
     * events.
     *
     * @param screen screen the parser will mutate
     * @param options parser options, or {@code null} for implementation defaults
     * @param semanticEventListener listener for higher-level terminal events
     * @return configured parser
     */
    default TerminalStreamParser createParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener
    ) {
        return createParser(screen, options, semanticEventListener, TerminalOperationListener.IGNORE);
    }

    /**
     * Creates a parser that mutates the supplied screen and emits both semantic
     * events and low-level operation events.
     *
     * @param screen screen the parser will mutate
     * @param options parser options, or {@code null} for implementation defaults
     * @param semanticEventListener listener for higher-level terminal events
     * @param operationListener listener for replayable screen operations
     * @return configured parser
     */
    TerminalStreamParser createParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener,
            TerminalOperationListener operationListener
    );

    /**
     * Creates a parser that can answer terminal queries through the supplied
     * host responder.
     * Plugins that do not support host replies inherit this default, which
     * ignores the responder.
     */
    default TerminalStreamParser createParser(
            TerminalScreen screen,
            TerminalParserOptions options,
            TerminalSemanticEventListener semanticEventListener,
            TerminalOperationListener operationListener,
            TerminalHostResponder hostResponder
    ) {
        return createParser(screen, options, semanticEventListener, operationListener);
    }

}
