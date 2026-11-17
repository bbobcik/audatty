package cz.auderis.audatty.app.gui.sftp;

import cz.auderis.audatty.ssh.SftpEndpoint;
import cz.auderis.audatty.ssh.SftpFileEntry;
import cz.auderis.audatty.ssh.SftpLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.swing.JLabel;
import javax.swing.JTable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class SftpFilePaneTest {
    @org.junit.jupiter.api.Test
    void appearanceUsesTwoPixelBorder() {
        var appearance = new SftpPaneAppearance(java.awt.Color.GRAY, null);
        assertThat(appearance.border().getThickness()).isEqualTo(2);
    }
    private static final Instant NOW = Instant.parse("2026-11-17T12:00:00Z");

    @ParameterizedTest
    @CsvSource(value = {
            "8192|8192 B", "8193|8 KiB", "1048575|1023 KiB",
            "1048576|1.0 MiB", "1572864|1.5 MiB", "1073741824|1.0 GiB"
    }, delimiter = '|')
    void formatsBytesAtBinaryThresholds(long bytes, String expected) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var table = table(List.of(entry("data", bytes, NOW, 0644, false)));
            assertThat(cell(table, 0, 2).getText()).isEqualTo(expected);
            assertThat(table.getValueAt(0, 2)).isEqualTo(bytes);
        });
    }

    @Test
    void sortsPermissionsByReadClassesThenExecuteAndWrite() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var table = table(List.of(entry("world", 1, NOW, 0004, false),
                    entry("none", 1, NOW, 0, true),
                    entry("owner-write", 1, NOW, 0600, false),
                    entry("group", 1, NOW, 0040, false),
                    entry("owner-execute", 1, NOW, 0401, false),
                    entry("owner-only", 1, NOW, 0400, false),
                    entry("owner-execute-write", 1, NOW, 0700, false),
                    entry("unknown", 1, NOW, null, false)));
            table.getRowSorter().toggleSortOrder(4);
            assertThat(IntStream.range(0, table.getRowCount()).mapToObj(index -> table.getValueAt(index, 1)).toList())
                    .containsExactly("owner-execute-write", "owner-execute", "owner-write", "owner-only",
                            "group", "world", "none", "unknown");
            assertThat(cell(table, 6, 4).getForeground()).isNotEqualTo(cell(table, 0, 4).getForeground());
            assertThat(cell(table, 0, 4).getHorizontalAlignment()).isEqualTo(SwingConstants.RIGHT);
        });
    }

    @Test
    void rendersSemanticIconsAndModificationAgeBands() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var table = table(List.of(entry("settings.conf", 8, NOW.minusSeconds(3599), 0644, false),
                    entry("archive.tar.gz", 9, NOW.minusSeconds(3600), 0644, false),
                    entry("image.png", 10, NOW.minusSeconds(86399), 0644, false),
                    entry("report.pdf", 11, NOW.minusSeconds(86400), 0644, false),
                    entry("notes.txt", 12, NOW.plusSeconds(1), 0644, false)));
            assertThat(IntStream.range(0, 5).mapToObj(row -> cell(table, row, 0).getIcon()).toList())
                    .doesNotContainNull().doesNotHaveDuplicates();
            var hour = cell(table, 0, 3).getIcon();
            var day = cell(table, 1, 3).getIcon();
            assertThat(hour).isNotNull().isNotEqualTo(day);
            assertThat(day).isNotNull();
            assertThat(cell(table, 2, 3).getIcon()).isSameAs(day);
            assertThat(cell(table, 3, 3).getIcon()).isNull();
            assertThat(cell(table, 4, 3).getIcon()).isNull();
            for (int row = 0; row < table.getRowCount(); row++) {
                var timestamp = cell(table, row, 3);
                assertThat(timestamp.getHorizontalAlignment()).isEqualTo(SwingConstants.RIGHT);
                assertThat(timestamp.getForeground()).isEqualTo(table.getForeground());
            }
        });
    }

    private static JTable table(List<SftpFileEntry> rows) {
        var pane = new SftpFilePane(Clock.fixed(NOW, ZoneOffset.UTC));
        pane.complete(pane.invalidate(), new SftpLocation(new SftpEndpoint.Local(), "."), rows);
        return pane.files();
    }

    private static JLabel cell(JTable table, int row, int column) {
        return (JLabel) table.prepareRenderer(table.getCellRenderer(row, column), row, column);
    }

    private static SftpFileEntry entry(String name, long size, Instant time, Integer permissions, boolean inaccessible) {
        return new SftpFileEntry(name, "/" + name, SftpFileEntry.Kind.REGULAR, size, time, permissions, inaccessible);
    }
}
