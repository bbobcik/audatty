package cz.auderis.audatty.terminal.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Provides terminal buffer behavior for terminal core code.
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
     * Handles the cell at operation.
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
     * Handles the put operation.
     */
    public void put(int column, int row, TerminalCell cell) {
        validatePosition(column, row);
        cells.set(indexOf(column, row), cell);
    }
}
