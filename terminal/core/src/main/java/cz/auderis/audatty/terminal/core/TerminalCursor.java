package cz.auderis.audatty.terminal.core;

/**
 * Carries terminal cursor data across terminal core boundaries.
 */

public record TerminalCursor(int column, int row, boolean visible) {

    public TerminalCursor {
        if (column < 0) {
            throw new IllegalArgumentException("Cursor column must not be negative");
        }
        if (row < 0) {
            throw new IllegalArgumentException("Cursor row must not be negative");
        }
    }

    /**
     * Handles the home operation.
     */
    public static TerminalCursor home() {
        return new TerminalCursor(0, 0, true);
    }
}
