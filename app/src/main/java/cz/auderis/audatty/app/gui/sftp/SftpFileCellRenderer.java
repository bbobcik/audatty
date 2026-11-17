package cz.auderis.audatty.app.gui.sftp;

import javax.swing.Icon;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.Locale;

@SuppressWarnings("serial")
final class SftpFileCellRenderer extends DefaultTableCellRenderer {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());
    private static final long KIB = 1L << 10;
    private static final long MIB = 1L << 20;
    private static final String[] LARGE_UNITS = {"MiB", "GiB", "TiB", "PiB", "EiB"};
    private static final Duration ONE_HOUR = Duration.ofHours(1);
    private static final Duration ONE_DAY = Duration.ofDays(1);

    private final Clock clock;

    SftpFileCellRenderer(Clock clock) {
        this.clock = clock;
        putClientProperty("html.disable", true);
        setHorizontalTextPosition(SwingConstants.RIGHT);
    }

    @Override public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                             boolean focused, int row, int column) {
        // DefaultTableCellRenderer remembers custom foregrounds across cells.
        setForeground(null);
        super.getTableCellRendererComponent(table, value, selected, focused, row, column);
        setIcon(null);
        setToolTipText(null);
        getAccessibleContext().setAccessibleName(null);
        setHorizontalAlignment(value instanceof Long ? SwingConstants.RIGHT : SwingConstants.LEADING);
        switch (value) {
            case SftpEntryIcon type -> {
                setText("");
                setIcon(type);
                setToolTipText(type.description());
                getAccessibleContext().setAccessibleName(type.description());
                setHorizontalAlignment(SwingConstants.CENTER);
            }
            case Long bytes -> {
                setText(formatSize(bytes));
                if (bytes > 8 * KIB) setToolTipText(bytes + " B");
            }
            case Instant instant -> {
                setText(DATE.format(instant));
                setHorizontalAlignment(SwingConstants.RIGHT);
                var age = Duration.between(instant, clock.instant());
                if (!age.isNegative() && age.compareTo(ONE_HOUR) < 0) {
                    markFreshness(Freshness.HOUR);
                } else if (!age.isNegative() && age.compareTo(ONE_DAY) < 0) {
                    markFreshness(Freshness.DAY);
                }
            }
            case Permissions permissions -> {
                setHorizontalAlignment(SwingConstants.RIGHT);
                setText(permissions.mode() == null ? permissions.inaccessible() ? "Restricted" : ""
                        : String.format(Locale.ROOT, "%04o", permissions.mode()));
                if (permissions.inaccessible()) {
                    highlight(0xA92730, 0xFFAEA8, "Appears inaccessible to this account");
                }
            }
            case null, default -> { }
        }
        return this;
    }

    private void markFreshness(Freshness freshness) {
        setIcon(freshness);
        describe(freshness.hint);
    }

    private void highlight(int onLight, int onDark, String hint) {
        setForeground(new Color(isDark(getBackground()) ? onDark : onLight));
        describe(hint);
    }

    private void describe(String hint) {
        setToolTipText(hint);
        getAccessibleContext().setAccessibleName(getText() + " · " + hint);
    }

    private static boolean isDark(Color background) {
        return 299 * background.getRed() + 587 * background.getGreen()
                + 114 * background.getBlue() < 140_000;
    }

    private enum Freshness implements Icon {
        HOUR(360, 0x207848, 0x8FE4A8, "Modified less than one hour ago"),
        DAY(180, 0x3069BB, 0xA6C9FF, "Modified less than 24 hours ago");

        private static final int SIZE = 9;
        private final int sweep;
        private final Color onLight;
        private final Color onDark;
        private final String hint;

        Freshness(int sweep, int onLight, int onDark, String hint) {
            this.sweep = sweep;
            this.onLight = new Color(onLight);
            this.onDark = new Color(onDark);
            this.hint = hint;
        }

        @Override public int getIconWidth() { return SIZE; }

        @Override public int getIconHeight() { return SIZE; }

        @Override public void paintIcon(Component component, Graphics graphics, int x, int y) {
            var canvas = (Graphics2D) graphics.create();
            try {
                canvas.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                canvas.setColor(isDark(component.getBackground()) ? onDark : onLight);
                canvas.fillArc(x, y, SIZE, SIZE, -90, sweep);
            } finally {
                canvas.dispose();
            }
        }
    }

    private static String formatSize(long bytes) {
        if (bytes <= 8 * KIB) return bytes + " B";
        if (bytes < MIB) return bytes / KIB + " KiB";
        long unit = MIB;
        int index = 0;
        while (index + 1 < LARGE_UNITS.length && bytes / unit >= KIB) {
            unit *= KIB;
            index++;
        }
        return String.format(Locale.ROOT, "%.1f %s", (double) bytes / unit, LARGE_UNITS[index]);
    }

    record Permissions(Integer mode, boolean inaccessible) {
        private static final Comparator<Integer> READ_EXECUTE_WRITE = Comparator
                .comparingInt((Integer mode) -> mode & 0444)
                .thenComparingInt(mode -> (mode & 0111) == 0 ? 0 : 1)
                .thenComparingInt(mode -> (mode & 0222) == 0 ? 0 : 1);
        static final Comparator<Permissions> SORT_ORDER = Comparator.comparing(Permissions::mode,
                Comparator.nullsLast(READ_EXECUTE_WRITE.reversed()));
    }
}
