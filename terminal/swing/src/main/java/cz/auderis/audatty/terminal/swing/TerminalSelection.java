package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalCapture;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalTextMatch;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.Optional;

/** Owns selection gestures and their frozen capture snapshots. */
final class TerminalSelection {
    private static final Comparator<Point> ORDER = Comparator.comparingLong(Point::row).thenComparingInt(Point::column);
    private final TerminalScreen screen;
    private Point anchor;
    private Point end;
    private Saved frozen;
    private Saved previous;
    private boolean rectangular;
    private boolean alternate;
    private boolean selecting;

    TerminalSelection(TerminalScreen screen) { this.screen = screen; }

    void clear() {
        remember();
        anchor = null;
        end = null;
        frozen = null;
        selecting = false;
    }

    void invalidateEndpoints() { anchor = null; end = null; }
    boolean hasSelection() { return frozen != null || (anchor != null && end != null); }
    boolean hasAny() { return frozen != null || anchor != null; }
    boolean hasPrevious() { return previous != null; }

    Optional<Bounds> restore() {
        var prior = previous;
        if (prior == null || prior.alternate() != screen.alternateScreen()) return Optional.empty();
        var original = prior.captures().primary();
        if (original.isEmpty() || !original.equals(sample(prior.anchor(), prior.end(), prior.captures().mode()))) {
            return Optional.empty();
        }
        previous = frozen;
        anchor = prior.anchor();
        end = prior.end();
        alternate = prior.alternate();
        rectangular = prior.captures().mode() == TerminalPanel.SelectionMode.BLOCK;
        selecting = false;
        freeze();
        return Optional.of(new Bounds(Math.min(anchor.row(), end.row()), Math.max(anchor.row(), end.row())));
    }

    void begin(int column, long row, boolean block, int clicks) {
        selecting = true;
        remember();
        frozen = null;
        rectangular = block;
        alternate = screen.alternateScreen();
        Point point = new Point(column, row);
        if (clicks >= 3) {
            anchor = new Point(0, row);
            end = new Point(screen.size().columns() - 1, row);
        } else if (clicks == 2) {
            selectWord(point);
        } else {
            anchor = point;
            end = point;
        }
    }

    boolean finish(int column, long row, int clicks) {
        if (!selecting) return false;
        selecting = false;
        if (clicks <= 1) end = new Point(column, row);
        freeze();
        return true;
    }

    boolean drag(int column, long row) {
        if (!selecting) return false;
        frozen = null;
        end = new Point(column, row);
        return true;
    }

    void selectMatch(TerminalTextMatch match) {
        remember();
        anchor = new Point(match.firstColumn(), match.line());
        end = new Point(match.lastColumn(), match.line());
        rectangular = false;
        alternate = screen.alternateScreen();
        freeze();
    }

    long extend(int horizontal, int vertical) {
        long first = screen.firstCapturableLine();
        long last = screen.scrolledLineCount() + screen.size().rows() - 1;
        if (anchor == null || end == null || alternate != screen.alternateScreen()
                || anchor.row() < first || end.row() < first) {
            remember();
            anchor = new Point(screen.cursor().column(), screen.scrolledLineCount() + screen.cursor().row());
            end = anchor;
            rectangular = false;
            alternate = screen.alternateScreen();
        }
        long row = Math.clamp(end.row() + vertical, first, last);
        int column = Math.clamp(end.column() + horizontal, 0, screen.capturableLineColumns(row) - 1);
        end = new Point(column, row);
        freeze();
        return row;
    }

    Optional<TerminalCapture> capture() {
        return frozen != null ? frozen.captures().primary() : sample(mode());
    }

    TerminalPanel.SelectionCaptures captures() {
        if (frozen != null) return frozen.captures();
        var captures = new EnumMap<TerminalPanel.SelectionMode, TerminalCapture>(TerminalPanel.SelectionMode.class);
        for (var mode : TerminalPanel.SelectionMode.values()) sample(mode).ifPresent(value -> captures.put(mode, value));
        return new TerminalPanel.SelectionCaptures(mode(), captures);
    }

    boolean contains(int column, long row) {
        if (anchor == null || end == null || alternate != screen.alternateScreen()) return false;
        Point start = ORDER.compare(anchor, end) <= 0 ? anchor : end;
        Point finish = start == anchor ? end : anchor;
        if (row < start.row() || row > finish.row()) return false;
        if (rectangular) return column >= Math.min(start.column(), finish.column()) && column <= Math.max(start.column(), finish.column());
        int from = row == start.row() ? start.column() : 0;
        int to = row == finish.row() ? finish.column() : screen.size().columns() - 1;
        return column >= from && column <= to;
    }

    private TerminalPanel.SelectionMode mode() {
        return rectangular ? TerminalPanel.SelectionMode.BLOCK : TerminalPanel.SelectionMode.LINE;
    }

    private void freeze() {
        frozen = null;
        var captures = captures();
        if (!captures.captures().isEmpty()) frozen = new Saved(anchor, end, alternate, captures);
    }

    private void remember() { if (frozen != null) previous = frozen; }

    private Optional<TerminalCapture> sample(TerminalPanel.SelectionMode mode) {
        if (anchor == null || end == null || alternate != screen.alternateScreen()) return Optional.empty();
        return sample(anchor, end, mode);
    }

    private Optional<TerminalCapture> sample(Point from, Point to, TerminalPanel.SelectionMode mode) {
        return TerminalCapture.sample(screen, new TerminalCapture.Point(from.row(), from.column()),
                new TerminalCapture.Point(to.row(), to.column()), mode == TerminalPanel.SelectionMode.BLOCK);
    }

    private void selectWord(Point point) {
        String line = screen.absoluteLineText(point.row(), 0, screen.size().columns() - 1);
        int start = Math.min(point.column(), line.length() - 1);
        if (start < 0 || Character.isWhitespace(line.charAt(start))) {
            anchor = point;
            end = point;
            return;
        }
        int finish = start;
        while (start > 0 && !Character.isWhitespace(line.charAt(start - 1))) start--;
        while (finish + 1 < line.length() && !Character.isWhitespace(line.charAt(finish + 1))) finish++;
        anchor = new Point(start, point.row());
        end = new Point(finish, point.row());
    }

    record Bounds(long first, long last) {}
    private record Point(int column, long row) {}
    private record Saved(Point anchor, Point end, boolean alternate, TerminalPanel.SelectionCaptures captures) {}
}
