package cz.auderis.audatty.terminal.core;

/**
 * Carries terminal parser options data across terminal core boundaries.
 */

public record TerminalParserOptions(int maxStringControlBytes) {

    public static final int DEFAULT_MAX_STRING_CONTROL_BYTES = 8_192;

    public TerminalParserOptions {
        if (maxStringControlBytes < 1) {
            throw new IllegalArgumentException("Maximum string-control bytes must be positive");
        }
    }

    /**
     * Handles the defaults operation.
     */
    public static TerminalParserOptions defaults() {
        return new TerminalParserOptions(DEFAULT_MAX_STRING_CONTROL_BYTES);
    }

}
