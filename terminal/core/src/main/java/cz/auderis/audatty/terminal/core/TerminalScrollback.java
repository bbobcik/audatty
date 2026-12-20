package cz.auderis.audatty.terminal.core;

/**
 * Bounded ring buffer of historic screen rows.
 * <p>
 * Appending is O(1); once the limit is reached the oldest row is overwritten.
 * Storage grows by doubling up to the limit, so a large configured limit does
 * not allocate its full capacity up front.
 * Index {@code 0} is the oldest retained row.
 */
final class TerminalScrollback {

    private static final int INITIAL_CAPACITY = 64;

    private final int limit;
    private record Row(TerminalCell[] cells, boolean softWrapped) {}

    private Row[] rows;
    private int start;
    private int size;

    TerminalScrollback(int limit) {
        this.limit = limit;
        this.rows = new Row[Math.min(limit, INITIAL_CAPACITY)];
    }

    int size() {
        return size;
    }

    /**
     * Appends a row, discarding the oldest row when the limit is reached.
     * The array is retained as-is and must not be modified afterwards.
     */
    void add(TerminalCell[] cells, boolean softWrapped) {
        if (limit == 0) {
            return;
        }
        Row row = new Row(cells, softWrapped);
        if (size < rows.length) {
            rows[(start + size) % rows.length] = row;
            size++;
            return;
        }
        if (rows.length < limit) {
            grow();
            rows[size++] = row;
            return;
        }
        rows[start] = row;
        start = (start + 1) % rows.length;
    }

    private void grow() {
        Row[] grown = new Row[Math.min(limit, rows.length * 2)];
        for (int index = 0; index < size; index++) {
            grown[index] = rows[(start + index) % rows.length];
        }
        rows = grown;
        start = 0;
    }

    /**
     * Returns a retained row; index {@code 0} is the oldest.
     */
    TerminalCell[] get(int index) {
        return row(index).cells();
    }

    boolean softWrapped(int index) {
        return row(index).softWrapped();
    }

    TerminalCapture.Row snapshotRow(int index) {
        var row = row(index);
        return TerminalCapture.Row.detached(row.cells(), row.softWrapped());
    }

    private Row row(int index) {
        if (index < 0 || index >= size) {
            throw new IndexOutOfBoundsException("Scrollback row outside retained range: " + index);
        }
        return rows[(start + index) % rows.length];
    }

    void clear() {
        rows = new Row[Math.min(limit, INITIAL_CAPACITY)];
        start = 0;
        size = 0;
    }
}
