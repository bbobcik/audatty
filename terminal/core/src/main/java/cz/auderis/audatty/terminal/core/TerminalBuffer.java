package cz.auderis.audatty.terminal.core;

import java.util.Arrays;
import java.util.BitSet;

/**
 * Rectangular storage for the visible cells of a {@link TerminalScreen}.
 * <p>
 * The buffer deliberately has no cursor, scrollback, protocol, or rendering
 * behavior.
 * Cells are stored as an array of row arrays addressed through a rotating
 * origin, so scrolling the whole buffer is O(columns) and scrolling a region
 * moves row references instead of copying cells.
 * The buffer also records which rows changed since the last call to
 * {@link #consumeDirtyRows(BitSet)} so renderers can repaint only damaged rows.
 */

public final class TerminalBuffer {

    private final TerminalSize size;
    private final TerminalCell[][] rows;
    private final boolean[] softWrapped;
    private final BitSet dirtyRows;
    private int origin;
    private long contentRevision;

    public TerminalBuffer(TerminalSize size) {
        this(size, TerminalTextStyle.defaults());
    }

    public TerminalBuffer(TerminalSize size, TerminalTextStyle blankStyle) {
        this.size = size;
        this.rows = new TerminalCell[size.rows()][];
        this.softWrapped = new boolean[size.rows()];
        final TerminalCell blank = TerminalCell.blank(blankStyle);
        for (int row = 0; row < rows.length; row++) {
            rows[row] = blankRow(size.columns(), blank);
        }
        this.dirtyRows = new BitSet(size.rows());
        this.dirtyRows.set(0, size.rows());
    }

    private static TerminalCell[] blankRow(int columns, TerminalCell blank) {
        TerminalCell[] row = new TerminalCell[columns];
        Arrays.fill(row, blank);
        return row;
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
        return rows[physical(row)][column];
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

    private int physical(int row) {
        final int index = origin + row;
        return index >= rows.length ? index - rows.length : index;
    }

    /**
     * Stores a cell at a zero-based terminal coordinate.
     *
     * @throws IndexOutOfBoundsException when the column or row is outside the
     *                                   configured size
     */
    public void put(int column, int row, TerminalCell cell) {
        validatePosition(column, row);
        TerminalCell[] cells = rows[physical(row)];
        if (!cell.equals(cells[column])) contentRevision++;
        cells[column] = cell;
        dirtyRows.set(row);
    }

    /**
     * Returns a copy of one row.
     */
    TerminalCell[] rowCopy(int row) {
        validatePosition(0, row);
        return rows[physical(row)].clone();
    }

    boolean softWrapped(int row) {
        return softWrapped[physical(row)];
    }

    void setSoftWrapped(int row, boolean wrapped) {
        softWrapped[physical(row)] = wrapped;
    }

    /**
     * Fills one row with a blank cell.
     */
    void clearRow(int row, TerminalCell blank) {
        validatePosition(0, row);
        TerminalCell[] cells = rows[physical(row)];
        for (TerminalCell cell : cells) {
            if (!blank.equals(cell)) {
                contentRevision++;
                break;
            }
        }
        Arrays.fill(cells, blank);
        setSoftWrapped(row, false);
        dirtyRows.set(row);
    }

    /**
     * Scrolls rows {@code top..bottom} up by one and blanks the bottom row.
     *
     * @return the row that left the region; it is detached from the buffer and
     * may be retained by the caller without copying
     */
    TerminalCell[] scrollUp(int top, int bottom, TerminalCell blank) {
        contentRevision++;
        final TerminalCell[] removed = rows[physical(top)];
        if (top == 0 && bottom == rows.length - 1) {
            origin = physical(1);
        } else {
            for (int row = top; row < bottom; row++) {
                rows[physical(row)] = rows[physical(row + 1)];
                setSoftWrapped(row, softWrapped(row + 1));
            }
        }
        rows[physical(bottom)] = blankRow(size.columns(), blank);
        setSoftWrapped(bottom, false);
        dirtyRows.set(top, bottom + 1);
        return removed;
    }

    /**
     * Scrolls rows {@code top..bottom} down by one and blanks the top row.
     */
    void scrollDown(int top, int bottom, TerminalCell blank) {
        contentRevision++;
        for (int row = bottom; row > top; row--) {
            rows[physical(row)] = rows[physical(row - 1)];
            setSoftWrapped(row, softWrapped(row - 1));
        }
        rows[physical(top)] = blankRow(size.columns(), blank);
        setSoftWrapped(top, false);
        dirtyRows.set(top, bottom + 1);
    }

    /**
     * Marks every row as changed.
     */
    void markAllDirty() {
        dirtyRows.set(0, size.rows());
    }

    long contentRevision() {
        return contentRevision;
    }

    /**
     * Adds the rows changed since the previous call to {@code target} and
     * clears the buffer's change record.
     */
    void consumeDirtyRows(BitSet target) {
        target.or(dirtyRows);
        dirtyRows.clear();
    }
}
