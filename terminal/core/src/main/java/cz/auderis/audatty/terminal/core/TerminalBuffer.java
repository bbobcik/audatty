package cz.auderis.audatty.terminal.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Rectangular storage for the visible cells of a {@link TerminalScreen}.
 * <p>
 * The buffer deliberately has no cursor, scrollback, protocol, or rendering
 * behavior.
 * It is a bounds-checked row-major array of {@link TerminalCell} values used by
 * screen operations that shift, copy, clear, and resize terminal contents.
 */

public final class TerminalBuffer {

    private final TerminalSize size;
    private final List<TerminalCell> cells;

    public TerminalBuffer(TerminalSize size) {
        this(size, TerminalTextStyle.defaults());
    }

    public TerminalBuffer(TerminalSize size, TerminalTextStyle blankStyle) {
        this.size = size;
        this.cells = new ArrayList<>(Collections.nCopies(size.columns() * size.rows(), TerminalCell.blank(blankStyle)));
    }

    /**
     * Handles the size operation.
     */
    public TerminalSize size() {
        return size;
    }

    /**
     * Returns the cell at a zero-based terminal coordinate.
     *
     * @throws IndexOutOfBoundsException when the column or row is outside the
     *                                   configured size
     */
    public TerminalCell cellAt(int column, int row) {
        validatePosition(column, row);
        return cells.get(indexOf(column, row));
    }

    /**
     * Validates the validate position input before it is used.
     */
    private void validatePosition(int column, int row) {
        if (column < 0 || column >= size.columns()) {
            throw new IndexOutOfBoundsException("Column outside terminal buffer: " + column);
        }
        if (row < 0 || row >= size.rows()) {
            throw new IndexOutOfBoundsException("Row outside terminal buffer: " + row);
        }
    }

    private int indexOf(int column, int row) {
        return row * size.columns() + column;
    }

    /**
     * Stores a cell at a zero-based terminal coordinate.
     *
     * @throws IndexOutOfBoundsException when the column or row is outside the
     *                                   configured size
     */
    public void put(int column, int row, TerminalCell cell) {
        validatePosition(column, row);
        cells.set(indexOf(column, row), cell);
    }
}
