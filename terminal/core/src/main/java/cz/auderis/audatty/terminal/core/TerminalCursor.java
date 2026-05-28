package cz.auderis.audatty.terminal.core;

public record TerminalCursor(int column, int row, boolean visible) {

    public TerminalCursor {
        if (column < 0) {
            throw new IllegalArgumentException("Cursor column must not be negative");
        }
        if (row < 0) {
            throw new IllegalArgumentException("Cursor row must not be negative");
        }
    }

    public static TerminalCursor home() {
        return new TerminalCursor(0, 0, true);
    }
}
