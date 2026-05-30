package cz.auderis.audatty.terminal.swing;

/**
 * Zero-based terminal cell coordinate used by Swing input encoders.
 *
 * @param column terminal column
 * @param row    terminal row
 */
public record TerminalPoint(int column, int row) {

    public TerminalPoint {
        if (column < 0) {
            throw new IllegalArgumentException("Terminal column must not be negative");
        }
        if (row < 0) {
            throw new IllegalArgumentException("Terminal row must not be negative");
        }
    }

}
