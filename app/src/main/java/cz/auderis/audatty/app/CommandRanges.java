package cz.auderis.audatty.app;

import cz.auderis.audatty.terminal.core.TerminalCapture;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Map;

/** Bounded marker positions, scoped to the current connection attempt. */
final class CommandRanges {
    private static final int LIMIT = 100;

    record Position(long epoch, long line, int column) {
        TerminalCapture.Point point() {
            return new TerminalCapture.Point(line, column);
        }
    }

    record Block(Position command, Position output, Position end, Integer exitCode, Instant completedAt) {}

    private final ArrayDeque<Block> completed = new ArrayDeque<>();
    private Position command;
    private Position output;

    void observe(TerminalSemanticEvent event, Instant observedAt) {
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
            case "D" -> {
                if (output != null && position != null && position.epoch() == output.epoch()
                        && (position.line() > output.line()
                        || (position.line() == output.line() && position.column() > output.column()))) {
                    completed.addLast(new Block(command != null && command.epoch() == output.epoch() ? command : null,
                            output, position, exitCode(values.get("parameters")), observedAt));
                    if (completed.size() > LIMIT) {
                        completed.removeFirst();
                    }
                }
                abandon();
            }
            default -> abandon();
        }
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

    static java.util.Optional<TerminalCapture> sample(cz.auderis.audatty.terminal.core.TerminalScreen screen,
                                                    Position from, Position until) {
        if (from == null || until == null || from.epoch() != until.epoch()
                || from.epoch() != screen.captureEpoch() || screen.alternateScreen()
                || from.line() > until.line() || (from.line() == until.line() && from.column() >= until.column())) {
            return java.util.Optional.empty();
        }
        long lastLine = until.line();
        int lastColumn = until.column() - 1;
        if (lastColumn < 0) {
            lastLine--;
            lastColumn = screen.capturableLineColumns(lastLine) - 1;
        }
        return TerminalCapture.sample(screen, from.point(), new TerminalCapture.Point(lastLine, lastColumn), false);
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
