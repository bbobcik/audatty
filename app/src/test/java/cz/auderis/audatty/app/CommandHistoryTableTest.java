package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.CommandRangesFixture;
import cz.auderis.audatty.app.session.CommandRanges;
import cz.auderis.audatty.settings.CommandHistorySettings;
import cz.auderis.audatty.terminal.core.TerminalParser;
import cz.auderis.audatty.terminal.core.TerminalParserOptions;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSemanticEventType;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.TerminalTextMatch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import java.awt.Color;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

class CommandHistoryTableTest {
    private static final Instant NOW = Instant.parse("2026-11-14T11:30:45Z");
    private static final Instant COMPLETED = NOW.minusSeconds(60);
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneId.of("Europe/Prague"));
    private static final Locale LOCALE = Locale.GERMANY;

    @ParameterizedTest
    @CsvSource({"-1, Just now", "0, Just now", "5, 5 sec ago", "59, 59 sec ago", "60, 1 min ago",
                "3600, 1 hr ago", "86400, 1 day ago", "172800, 2 days ago"})
    void showsElapsedTimeInUsefulUnits(long seconds, String expected) {
        assertThat(CommandHistoryTable.relativeTimestamp(NOW.minusSeconds(seconds), NOW)).isEqualTo(expected);
    }

    @Test
    void showsCommandsWithLocalizedTimestampTooltipsAndColorsOnlyMatchingTimestamps() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var fixture = new HistoryFixture(32);
            fixture.complete("$ ", "pwd", "root\r\n", 0);
            fixture.complete("$ ", "<html>ls", "", 3);
            var table = fixture.table(() -> true);
            table.setForeground(Color.BLACK);
            table.setBackground(Color.WHITE);
            table.setSize(table.getPreferredScrollableViewportSize());
            table.doLayout();

            assertThat(table.getColumnCount()).isEqualTo(2);
            assertThat(table.getValueAt(0, 0)).isEqualTo("<html>ls");
            assertThat(table.getValueAt(1, 0)).isEqualTo("pwd");
            assertThat(table.getValueAt(0, 1)).isEqualTo("1 min ago");
            var command = render(table, 0, 0);
            assertThat(command.getForeground()).isEqualTo(Color.BLACK);
            assertThat(command.getClientProperty("html.disable")).isEqualTo(true);
            assertThat(render(table, 0, 1).getForeground()).isEqualTo(Color.decode("#B45309"));
            assertThat(render(table, 1, 1).getForeground()).isEqualTo(Color.BLACK);

            String exact = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.LONG)
                    .withLocale(LOCALE).withZone(CLOCK.getZone()).format(COMPLETED);
            assertThat(tooltip(table, 0, 1)).isEqualTo(exact);
            assertThat(tooltip(table, 0, 0)).isNull();
        });
    }

    @Test
    void usesOnlyTheCurrentRangeAndShortensLongOrMultilineCommands() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var fixture = new HistoryFixture(400);
            fixture.complete("$ ", "x".repeat(300), "", 0);
            fixture.complete("$ ", "echo first\r\nsecond", "", 0);
            var attempt = new AtomicBoolean(true);
            var table = fixture.table(attempt::get);

            assertThat(table.getValueAt(0, 0)).isEqualTo("echo first…");
            assertThat(table.getValueAt(1, 0)).isEqualTo("x".repeat(256) + "…");
            attempt.set(false);
            assertThat(table.getValueAt(0, 0)).isEqualTo("Command text unavailable");
            attempt.set(true);
            fixture.screen.setAlternateScreen(true);
            assertThat(table.getValueAt(0, 0)).isEqualTo("Command text unavailable");
        });
    }

    // The preview reads 256 cells; each command wraps and leaves a blank tail on its last row.
    @ParameterizedTest
    @CsvSource({"150,207,false", "150,256,false", "150,257,true", "80,207,false", "80,300,true"})
    void marksAWrappedCommandAsShortenedOnlyWhenTextIsLeftOut(int width, int length, boolean shortened) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var fixture = new HistoryFixture(width);
            fixture.complete("$ ", "x".repeat(length), "", 0);
            var table = fixture.table(() -> true);

            assertThat(table.getValueAt(0, 0)).isEqualTo("x".repeat(Math.min(length, 256)) + (shortened ? "…" : ""));
        });
    }

    @Test
    void skipsThePromptAtAPendingWrapAndRevealsTheCommandCells() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var fixture = new HistoryFixture(8);
            fixture.complete("12345678", "ls", "", 0);
            var table = fixture.table(() -> true);

            assertThat(table.getValueAt(0, 0)).isEqualTo("ls");
            assertThat(CommandRanges.revealMatch(fixture.screen, table.blockAt(0)))
                    .contains(new TerminalTextMatch(1, 0, 1));
        });
    }

    private static JLabel render(CommandHistoryTable table, int row, int column) {
        return (JLabel) table.prepareRenderer(table.getCellRenderer(row, column), row, column);
    }

    private static String tooltip(CommandHistoryTable table, int row, int column) {
        var cell = table.getCellRect(row, column, true);
        var mouse = new MouseEvent(table, MouseEvent.MOUSE_MOVED, 0, 0, cell.x + 1, cell.y + 1, 0, false);
        return table.getToolTipText(mouse);
    }

    private static final class HistoryFixture {
        private final TerminalScreen screen;
        private final CommandRangesFixture ranges = new CommandRangesFixture();
        private final TerminalParser parser;

        private HistoryFixture(int width) {
            screen = new TerminalScreen(new TerminalSize(width, 12), 10);
            parser = new TerminalParser(screen, TerminalParserOptions.defaults(), event -> {
                if (event.type() == TerminalSemanticEventType.SHELL_INTEGRATION_MARKER) {
                    ranges.observe(event, COMPLETED);
                }
            });
        }

        private void complete(String prompt, String command, String output, int exitCode) {
            String stream = prompt + marker("B") + command + "\r\n" + marker("C") + output + marker("D;" + exitCode);
            parser.accept(stream.getBytes(StandardCharsets.UTF_8));
        }

        private CommandHistoryTable table(BooleanSupplier currentAttempt) {
            return new CommandHistoryTable(ranges.snapshot(), screen, currentAttempt, CommandHistorySettings.defaults(),
                    CLOCK, LOCALE);
        }

        private static String marker(String value) {
            return "\u001b]133;" + value + "\u0007";
        }
    }
}
