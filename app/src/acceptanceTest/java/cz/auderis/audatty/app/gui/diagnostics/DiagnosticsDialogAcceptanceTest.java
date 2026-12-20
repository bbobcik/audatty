package cz.auderis.audatty.app.gui.diagnostics;

import cz.auderis.audatty.app.logging.AudattyLogging;
import cz.auderis.audatty.app.logging.InternalLogBuffer;
import cz.auderis.audatty.app.logging.InternalLogLevel;
import cz.auderis.audatty.app.logging.InternalLogRecord;
import org.junit.jupiter.api.Test;

import javax.swing.*;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;

import static cz.auderis.audatty.test.SwingTestSupport.runOnEdtAndWait;
import static org.assertj.core.api.Assertions.assertThat;

class DiagnosticsDialogAcceptanceTest {
    @Test
    void startsAtLatestAndKeepsManualReadingPositionIndependentOfRecording() {
        var buffer = new InternalLogBuffer();
        var health = new UUID(0, 7);
        for (int i = 0; i < 80; i++) {
            buffer.append(new InternalLogRecord(Instant.EPOCH.plusSeconds(i), "test", "fixture", InternalLogLevel.INFO,
                    "event " + i, "", false, 0, i == 79 ? health : null));
        }
        var level = AudattyLogging.recordingLevel();
        var ref = new java.util.concurrent.atomic.AtomicReference<DiagnosticsDialog>();
        try {
            runOnEdtAndWait(() -> ref.set(new DiagnosticsDialog(null, buffer, new Font(Font.MONOSPACED, Font.PLAIN, 12))));
            runOnEdtAndWait(() -> {
                var dialog = ref.get();
                var table = children(dialog).filter(JTable.class::isInstance).map(JTable.class::cast).findFirst().orElseThrow();
                assertThat(table.getSelectedRow()).isEqualTo(79);
                table.setRowSelectionInterval(3, 3);
                table.scrollRectToVisible(table.getCellRect(0, 0, true));
                int position = table.getVisibleRect().y;
                buffer.append(new InternalLogRecord(Instant.EPOCH.plusSeconds(80), "test", "fixture", InternalLogLevel.ERROR,
                        "failure", "", false, 0));
                click(dialog, "Refresh");
                assertThat(table.getSelectedRow()).isEqualTo(3);
                assertThat(table.getVisibleRect().y).isEqualTo(position);
                click(dialog, "Jump to latest");
                assertThat(table.getSelectedRow()).isEqualTo(80);
                var filter = children(dialog).filter(JTextField.class::isInstance).map(JTextField.class::cast)
                        .filter(field -> "Filter text".equals(field.getAccessibleContext().getAccessibleName())).findFirst().orElseThrow();
                filter.setText("FAILURE");
                assertThat(table.getRowCount()).isOne();
                filter.setText("");
                var choices = children(dialog).filter(JComboBox.class::isInstance).map(JComboBox.class::cast).toList();
                assertThat(choices).extracting(box -> box.getAccessibleContext().getAccessibleName())
                        .contains("Recording level", "Show from", "SSH health ID");
                var scope = choices.stream().filter(box -> "SSH health ID".equals(box.getAccessibleContext().getAccessibleName()))
                        .findFirst().orElseThrow();
                scope.setSelectedItem(health.toString());
                assertThat(table.getRowCount()).isOne();
                scope.setSelectedItem("Unscoped");
                assertThat(table.getRowCount()).isEqualTo(80);
                assertThat(AudattyLogging.recordingLevel()).isEqualTo(level);
            });
        } finally {
            if (ref.get() != null) runOnEdtAndWait(ref.get()::dispose);
        }
    }

    private static void click(Container root, String text) {
        children(root).filter(JButton.class::isInstance).map(JButton.class::cast)
                .filter(button -> text.equals(button.getText())).findFirst().orElseThrow().doClick(0);
    }

    private static Stream<Component> children(Component root) {
        return root instanceof Container parent
                ? Stream.concat(Stream.of(root), Arrays.stream(parent.getComponents()).flatMap(DiagnosticsDialogAcceptanceTest::children))
                : Stream.of(root);
    }
}
