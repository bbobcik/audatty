package cz.auderis.audatty.app.session;

import cz.auderis.audatty.terminal.core.TerminalCapture;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import cz.auderis.audatty.terminal.core.TerminalTextMatch;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Bounded marker positions, scoped to the current connection attempt. */
public final class CommandRanges {
    private static final int LIMIT = 100;
    private static final int PREVIEW_CELLS = 256;

    public record Position(long epoch, long line, int column) {
        boolean precedes(Position other) {
            return epoch == other.epoch && (line < other.line || (line == other.line && column < other.column));
        }
    }

    public record Block(Position command, Position output, Position end, Integer exitCode, Instant completedAt) {
        public boolean hasOutput() {
            return !output.equals(end);
        }
    }

    public record Preview(TerminalCapture capture, boolean truncated) {}

    private record Bounds(TerminalCapture.Point start, TerminalCapture.Point end) {}

    private final ArrayDeque<Block> completed = new ArrayDeque<>();
    private Position command;
    private Position output;

    Optional<Block> observe(TerminalSemanticEvent event, Instant observedAt) {
        Map<String, String> values = event.attributes();
        Position position = parsePosition(values);
        switch (values.getOrDefault("marker", "")) {
            case "A" -> abandon();
            case "B" -> {
                abandon();
                command = position;
            }
            case "C" -> {
                if (output != null) {
                    command = null;
                }
                output = position;
            }
            case "D" -> { return complete(position, exitCode(values.get("parameters")), observedAt); }
            default -> abandon();
        }
        return Optional.empty();
    }

    private Optional<Block> complete(Position end, Integer exitCode, Instant observedAt) {
        Block completedBlock = null;
        if (output != null && end != null) {
            Position start = command != null && command.precedes(output) ? command : null;
            if (output.precedes(end) || (output.equals(end) && start != null)) {
                completedBlock = new Block(start, output, end, exitCode, observedAt);
                completed.addLast(completedBlock);
                if (completed.size() > LIMIT) {
                    completed.removeFirst();
                }
            }
        }
        abandon();
        return Optional.ofNullable(completedBlock);
    }

    private void abandon() {
        command = null;
        output = null;
    }

    void reset() {
        completed.clear();
        abandon();
    }

    List<Block> snapshot() {
        return List.copyOf(completed);
    }

    public static boolean available(TerminalScreen screen, Block block) {
        if (block.hasOutput()) {
            return bounds(screen, block.output(), block.end()).isPresent();
        }
        return !screen.alternateScreen() && block.end().epoch() == screen.captureEpoch()
                && screen.capturableLineColumns(block.end().line()) > 0;
    }

    public static Optional<TerminalCapture> sample(TerminalScreen screen, Position from, Position until) {
        return bounds(screen, from, until)
                .flatMap(range -> TerminalCapture.sample(screen, range.start(), range.end(), false));
    }

    public static Optional<TerminalTextMatch> revealMatch(TerminalScreen screen, Block block) {
        return bounds(screen, block.command(), block.output())
                .or(() -> bounds(screen, block.output(), block.end()))
                .map(range -> {
                    var start = range.start();
                    int right = start.line() == range.end().line() ? range.end().column()
                            : screen.capturableLineColumns(start.line()) - 1;
                    while (right > start.column()) {
                        var cell = screen.lineCellAt(right, start.line());
                        if (cell.width() == 0 || !TerminalCapture.visibleText(cell).isBlank()) {
                            break;
                        }
                        right--;
                    }
                    return new TerminalTextMatch(start.line(), start.column(), right);
                });
    }

    /** Reads the first logical line, up to a fixed number of cells, without retaining it with the markers. */
    public static Optional<Preview> commandPreview(TerminalScreen screen, Block block) {
        return bounds(screen, block.command(), block.output()).flatMap(range -> preview(screen, range));
    }

    private static Optional<Preview> preview(TerminalScreen screen, Bounds range) {
        long line = range.start().line();
        int left = range.start().column();
        int remaining = PREVIEW_CELLS;
        while (line < range.end().line()) {
            int columns = screen.capturableLineColumns(line);
            if (remaining <= columns - left || !screen.isSoftWrappedLine(line)) {
                int right = Math.min(columns, left + remaining) - 1;
                return preview(screen, range.start(), line, right, true);
            }
            remaining -= columns - left;
            line++;
            left = 0;
        }
        int right = Math.min(range.end().column(), left + remaining - 1);
        return preview(screen, range.start(), line, right, hasText(screen, line, right + 1, range.end().column()));
    }

    /** The range reaches the right margin of a wrapped command, so cells left out of a preview can all be blank. */
    private static boolean hasText(TerminalScreen screen, long line, int from, int to) {
        for (int column = from; column <= to; column++) {
            var cell = screen.lineCellAt(column, line);
            if (cell.width() > 0 && !TerminalCapture.visibleText(cell).isBlank()) return true;
        }
        return false;
    }

    private static Optional<Preview> preview(TerminalScreen screen, TerminalCapture.Point start,
                                             long endLine, int endColumn, boolean truncated) {
        return TerminalCapture.sample(screen, start, new TerminalCapture.Point(endLine, endColumn), false)
                .map(capture -> new Preview(capture, truncated));
    }

    private static Optional<Bounds> bounds(TerminalScreen screen, Position from, Position until) {
        if (from == null || until == null || !from.precedes(until)
                || from.epoch() != screen.captureEpoch() || screen.alternateScreen()) {
            return Optional.empty();
        }
        long firstLine = from.line();
        int firstColumn = from.column();
        int firstWidth = screen.capturableLineColumns(firstLine);
        if (firstWidth == 0) {
            return Optional.empty();
        }
        // A marker after a cell at the right margin can point at the pending wrap column.
        if (firstColumn == firstWidth && firstLine < until.line()) {
            firstLine++;
            firstColumn = 0;
        }
        long lastLine = until.line();
        int lastColumn = until.column() - 1;
        if (lastColumn < 0) {
            lastLine--;
            lastColumn = screen.capturableLineColumns(lastLine) - 1;
        }
        if (firstLine > lastLine || (firstLine == lastLine && firstColumn > lastColumn)
                || firstColumn < 0 || firstColumn >= screen.capturableLineColumns(firstLine)
                || lastColumn < 0 || lastColumn >= screen.capturableLineColumns(lastLine)) {
            return Optional.empty();
        }
        return Optional.of(new Bounds(new TerminalCapture.Point(firstLine, firstColumn),
                new TerminalCapture.Point(lastLine, lastColumn)));
    }

    private static Position parsePosition(Map<String, String> values) {
        String epoch = values.get("screenEpoch");
        String line = values.get("line");
        String column = values.get("column");
        if (epoch == null || line == null || column == null) {
            return null;
        }
        try {
            return new Position(Long.parseLong(epoch), Long.parseLong(line), Integer.parseInt(column));
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static Integer exitCode(String parameters) {
        if (parameters == null) {
            return null;
        }
        try {
            int separator = parameters.indexOf(';');
            return Integer.valueOf(separator < 0 ? parameters : parameters.substring(0, separator));
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
