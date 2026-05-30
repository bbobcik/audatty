package cz.auderis.audatty.terminal.swing;

/**
 * Carries terminal hyperlink range data across Swing terminal boundaries.
 */

record TerminalHyperlinkRange(
        String uri,
        String id,
        int startColumn,
        int startRow,
        int endColumn,
        int endRow) {

    TerminalHyperlinkRange {
        uri = uri == null ? "" : uri;
        id = id == null ? "" : id;
        startColumn = Math.max(-1, startColumn);
        startRow = Math.max(-1, startRow);
        endColumn = Math.max(-1, endColumn);
        endRow = Math.max(-1, endRow);
    }

    /**
     * Returns whether contains is true for the current state.
     */
    boolean contains(TerminalPoint point) {
        if (point == null || uri.isBlank() || startRow < 0 || endRow < 0 || startColumn < 0 || endColumn < 0) {
            return false;
        }
        if (point.row() < startRow || point.row() > endRow) {
            return false;
        }
        if (startRow == endRow) {
            return point.column() >= startColumn && point.column() < Math.max(startColumn + 1, endColumn);
        }
        if (point.row() == startRow) {
            return point.column() >= startColumn;
        }
        if (point.row() == endRow) {
            return point.column() < endColumn;
        }
        return true;
    }

}
