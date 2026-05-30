package cz.auderis.audatty.terminal.core;

/**
 * Carries terminal size data across terminal core boundaries.
 */

public record TerminalSize(int columns, int rows) {

    public TerminalSize {
        if (columns <= 0) {
            throw new IllegalArgumentException("Terminal columns must be positive");
        }
        if (rows <= 0) {
            throw new IllegalArgumentException("Terminal rows must be positive");
        }
    }
}
