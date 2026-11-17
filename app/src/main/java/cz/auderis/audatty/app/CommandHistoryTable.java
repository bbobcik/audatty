package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.CommandRanges;
import cz.auderis.audatty.settings.CommandHistorySettings;
import cz.auderis.audatty.terminal.core.TerminalScreen;

import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

final class CommandHistoryTable extends JTable {
    private static final long serialVersionUID = 1L;
    private static final int TIME_COLUMN = 1;
    private static final String UNAVAILABLE = "Command text unavailable";

    CommandHistoryTable(List<CommandRanges.Block> blocks, TerminalScreen screen, BooleanSupplier currentAttempt,
                        CommandHistorySettings settings, Clock clock, Locale locale) {
        var model = new HistoryModel(blocks, screen, currentAttempt, settings, clock, locale);
        setModel(model);
        setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        setFillsViewportHeight(true);
        setTransferHandler(null);
        getTableHeader().setReorderingAllowed(false);
        getAccessibleContext().setAccessibleName("Command History");
        var commandRenderer = new DefaultTableCellRenderer();
        commandRenderer.putClientProperty("html.disable", true);
        getColumnModel().getColumn(0).setCellRenderer(commandRenderer);
        var timeColumn = getColumnModel().getColumn(TIME_COLUMN);
        timeColumn.setCellRenderer(new TimestampRenderer(model));
        int timeWidth = getFontMetrics(getFont()).stringWidth("999 days ago") + 26;
        timeColumn.setPreferredWidth(timeWidth);
        timeColumn.setMinWidth(timeWidth);
        timeColumn.setMaxWidth(timeWidth);
        timeColumn.setResizable(false);
        setRowHeight(getFontMetrics(getFont()).getHeight() + 8);
        setPreferredScrollableViewportSize(new Dimension(570, 10 * getRowHeight()));
    }

    CommandRanges.Block blockAt(int row) {
        return ((HistoryModel) getModel()).rows.get(convertRowIndexToModel(row)).block();
    }

    static String relativeTimestamp(Instant completedAt, Instant now) {
        var elapsed = Duration.between(completedAt, now);
        if (elapsed.toSeconds() < 5) {
            return "Just now";
        }
        if (elapsed.toMinutes() < 1) {
            return elapsed.toSeconds() + " sec ago";
        }
        if (elapsed.toHours() < 1) {
            return elapsed.toMinutes() + " min ago";
        }
        if (elapsed.toDays() < 1) {
            return elapsed.toHours() + " hr ago";
        }
        return elapsed.toDays() == 1 ? "1 day ago" : elapsed.toDays() + " days ago";
    }

    private record Row(CommandRanges.Block block, Color color) {}

    private static final class HistoryModel extends AbstractTableModel {
        private static final long serialVersionUID = 1L;
        private final transient List<Row> rows;
        private final transient TerminalScreen screen;
        private final transient BooleanSupplier currentAttempt;
        private final transient Clock clock;
        private final transient DateTimeFormatter exactTime;

        private HistoryModel(List<CommandRanges.Block> blocks, TerminalScreen screen, BooleanSupplier currentAttempt,
                             CommandHistorySettings settings, Clock clock, Locale locale) {
            this.screen = screen;
            this.currentAttempt = currentAttempt;
            this.clock = clock;
            exactTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.LONG)
                    .withLocale(locale).withZone(clock.getZone());
            rows = blocks.reversed().stream().map(block -> {
                String color = settings.colorFor(block.exitCode());
                return new Row(block, color == null ? null : Color.decode(color));
            }).toList();
        }

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return 2; }
        @Override public String getColumnName(int column) { return column == TIME_COLUMN ? "Completed" : "Command"; }

        @Override
        public String getValueAt(int row, int column) {
            var block = rows.get(row).block();
            return column == TIME_COLUMN ? relativeTimestamp(block.completedAt(), clock.instant()) : commandText(block);
        }

        private String commandText(CommandRanges.Block block) {
            if (!currentAttempt.getAsBoolean()) {
                return UNAVAILABLE;
            }
            return CommandRanges.commandPreview(screen, block).map(preview -> {
                String text = preview.capture().plainText(true, true).stripTrailing();
                if (text.isBlank()) {
                    return UNAVAILABLE;
                }
                return preview.truncated() ? text + "…" : text;
            }).orElse(UNAVAILABLE);
        }
    }

    private static final class TimestampRenderer extends DefaultTableCellRenderer {
        private static final long serialVersionUID = 1L;
        private final HistoryModel model;

        private TimestampRenderer(HistoryModel model) {
            this.model = model;
            setHorizontalAlignment(JLabel.TRAILING);
        }

        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected, boolean focused,
                                                        int row, int column) {
            setForeground(null);
            super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            var entry = model.rows.get(table.convertRowIndexToModel(row));
            if (entry.color() != null) {
                setForeground(readableColor(entry.color(), getBackground()));
            }
            String exact = model.exactTime.format(entry.block().completedAt());
            setToolTipText(exact);
            getAccessibleContext().setAccessibleDescription(exact);
            return this;
        }

        private static Color readableColor(Color color, Color background) {
            double backgroundLight = luminance(background);
            if (contrast(luminance(color), backgroundLight) >= 4.5) {
                return color;
            }
            int endpoint = contrast(0, backgroundLight) > contrast(1, backgroundLight) ? 0 : 255;
            for (int step = 1; step < 8; step++) {
                var adjusted = new Color((color.getRed() * (8 - step) + endpoint * step) / 8,
                        (color.getGreen() * (8 - step) + endpoint * step) / 8,
                        (color.getBlue() * (8 - step) + endpoint * step) / 8);
                if (contrast(luminance(adjusted), backgroundLight) >= 4.5) {
                    return adjusted;
                }
            }
            return endpoint == 0 ? Color.BLACK : Color.WHITE;
        }

        private static double contrast(double first, double second) {
            return (Math.max(first, second) + 0.05) / (Math.min(first, second) + 0.05);
        }

        private static double luminance(Color color) {
            return 0.2126 * linearChannel(color.getRed()) + 0.7152 * linearChannel(color.getGreen())
                    + 0.0722 * linearChannel(color.getBlue());
        }

        private static double linearChannel(int channel) {
            double value = channel / 255.0;
            return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
        }
    }
}
