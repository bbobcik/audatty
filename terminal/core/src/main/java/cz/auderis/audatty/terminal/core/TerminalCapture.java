package cz.auderis.audatty.terminal.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.RandomAccess;

/** Immutable capture sampled from one screen state on its owning thread. */
public record TerminalCapture(List<Row> rows) {
    private static final int MAX_CAPTURE_CELLS = 65_536;

    public TerminalCapture {
        rows = List.copyOf(rows);
    }

    public record Point(long line, int column) {}

    public record Row(List<TerminalCell> cells, boolean softWrapped) {
        public Row {
            if (!(cells instanceof DetachedCells)) cells = List.copyOf(cells);
        }

        static Row detached(TerminalCell[] cells, boolean softWrapped) {
            return new Row(new DetachedCells(cells), softWrapped);
        }
    }

    /** A read-only view over a row that no longer belongs to a mutable screen buffer. */
    private static final class DetachedCells extends AbstractList<TerminalCell> implements RandomAccess {
        private final TerminalCell[] cells;

        private DetachedCells(TerminalCell[] cells) { this.cells = cells; }
        @Override public TerminalCell get(int index) { return cells[index]; }
        @Override public int size() { return cells.length; }
    }

    /** Captures complete local rows and shares the immutable rows already held in scrollback. */
    public static Optional<TerminalCapture> snapshotRows(TerminalScreen screen, long first, long last) {
        if (first > last || screen.capturableLineColumns(first) == 0 || screen.capturableLineColumns(last) == 0) {
            return Optional.empty();
        }
        var rows = new ArrayList<Row>();
        for (long line = first; line <= last; line++) rows.add(screen.snapshotRow(line));
        return Optional.of(new TerminalCapture(rows));
    }

    public static Optional<TerminalCapture> sample(TerminalScreen screen, Point anchor, Point end, boolean rectangle) {
        if (anchor.line() > end.line() || (anchor.line() == end.line() && anchor.column() > end.column())) {
            return sample(screen, end, anchor, rectangle);
        }
        if (screen.capturableLineColumns(anchor.line()) == 0 || screen.capturableLineColumns(end.line()) == 0
                || end.line() - anchor.line() >= MAX_CAPTURE_CELLS) {
            return Optional.empty();
        }
        List<Row> rows = new ArrayList<>();
        int budget = MAX_CAPTURE_CELLS;
        for (long line = anchor.line(); line <= end.line(); line++) {
            int width = screen.capturableLineColumns(line);
            int left = rectangle ? Math.min(anchor.column(), end.column()) : line == anchor.line() ? anchor.column() : 0;
            int right = rectangle ? Math.max(anchor.column(), end.column()) : line == end.line() ? end.column() : width - 1;
            left = Math.clamp(left, 0, width - 1);
            right = Math.clamp(right, left, width - 1);
            if (left > 0 && screen.lineCellAt(left, line).width() == 0) {
                left--;
            }
            budget -= right - left + 1;
            if (budget < 0) {
                return Optional.empty();
            }
            List<TerminalCell> cells = new ArrayList<>(right - left + 1);
            for (int column = left; column <= right; column++) {
                TerminalCell cell = screen.lineCellAt(column, line);
                if (cell.width() != 0) {
                    cells.add(cell);
                }
            }
            rows.add(new Row(cells, !rectangle && right == width - 1 && screen.isSoftWrappedLine(line)));
        }
        return Optional.of(new TerminalCapture(rows));
    }

    public String plainText(boolean joinSoftWraps, boolean preserveTrailingSpaces) {
        var result = new StringBuilder();
        try {
            writePlainText(result, joinSoftWraps, preserveTrailingSpaces);
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return result.toString();
    }

    public void writePlainText(Appendable output, boolean joinSoftWraps, boolean preserveTrailingSpaces) throws IOException {
        var line = new StringBuilder();
        for (int index = 0; index < rows.size(); index++) {
            Row row = rows.get(index);
            line.setLength(0);
            row.cells().forEach(cell -> line.append(visibleText(cell)));
            if (!preserveTrailingSpaces) stripTrailingWhitespace(line);
            output.append(line);
            if (index + 1 < rows.size() && !(joinSoftWraps && row.softWrapped())) {
                output.append(System.lineSeparator());
            }
        }
    }

    private static void stripTrailingWhitespace(StringBuilder line) {
        int end = line.length();
        while (end > 0) {
            int codePoint = line.codePointBefore(end);
            if (!Character.isWhitespace(codePoint)) break;
            end -= Character.charCount(codePoint);
        }
        line.setLength(end);
    }

    public static String visibleText(TerminalCell cell) {
        return cell.style().invisible() ? " ".repeat(cell.width()) : cell.text();
    }
}
