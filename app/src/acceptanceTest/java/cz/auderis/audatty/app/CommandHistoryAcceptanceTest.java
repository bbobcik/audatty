package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class CommandHistoryAcceptanceTest {
    @TempDir Path home;

    @Test
    void usesMarkerBoundedCommandTextAndKeepsHistoryUsableWhenNarrowed() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { }
            @Override public void resize(TerminalSize size) { }
            @Override public void close() { }
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status.connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            String longCommand = "printf " + "x".repeat(200);
            String stream = "$ " + marker("B") + longCommand + "\r\n" + marker("C") + "visible output\r\n"
                    + marker("D;130") + "$ " + marker("B") + "cd /tmp\r\n" + marker("C") + marker("D;3");
            edt(() -> session.terminalPanel.acceptOutput(stream.getBytes(StandardCharsets.UTF_8)));
            await(() -> session.coordinator.commandRanges().size() == 2);
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Command History…").doClick(0));
            var history = app.dialog("Command History");
            var table = edt(() -> children(history).filter(CommandHistoryTable.class::isInstance)
                    .map(CommandHistoryTable.class::cast).findFirst().orElseThrow());

            edt(() -> {
                assertThat(history.isResizable()).isTrue();
                assertThat(table.getValueAt(0, 0)).isEqualTo("cd /tmp");
                assertThat(table.getValueAt(1, 0)).isEqualTo(longCommand);
                assertThat(table.getValueAt(0, 1).toString()).matches("Just now|\\d+ sec ago");
                int originalCommandWidth = table.getColumnModel().getColumn(0).getWidth();
                int originalTimeWidth = table.getColumnModel().getColumn(1).getWidth();
                history.setSize(450, history.getHeight());
                history.validate();
                var commandBounds = table.getCellRect(1, 0, false);
                assertThat(commandBounds.width).isLessThan(originalCommandWidth);
                assertThat(table.getColumnModel().getColumn(1).getWidth()).isEqualTo(originalTimeWidth);
                var command = (JLabel) table.prepareRenderer(table.getCellRenderer(1, 0), 1, 0);
                var clipped = SwingUtilities.layoutCompoundLabel(command, command.getFontMetrics(command.getFont()),
                        command.getText(), command.getIcon(), command.getVerticalAlignment(), command.getHorizontalAlignment(),
                        command.getVerticalTextPosition(), command.getHorizontalTextPosition(), commandBounds,
                        new Rectangle(), new Rectangle(), command.getIconTextGap());
                assertThat(clipped).startsWith("printf ").endsWith("...");

                var timeCell = table.getCellRect(0, 1, true);
                var mouse = new MouseEvent(table, MouseEvent.MOUSE_MOVED, 0, 0,
                        timeCell.x + 1, timeCell.y + 1, 0, false);
                String exact = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.LONG)
                        .withLocale(Locale.getDefault(Locale.Category.FORMAT)).withZone(ZoneId.systemDefault())
                        .format(table.blockAt(0).completedAt());
                assertThat(table.getToolTipText(mouse)).isEqualTo(exact);
            });

            app.answer(history, "Next Failure");
            await(() -> table.getSelectedRow() == 0);
            app.answer(history, "Preview Capture");
            var capture = app.dialog("Capture Terminal");
            edt(() -> {
                var sources = children(capture).filter(JComboBox.class::isInstance).map(JComboBox.class::cast)
                        .findFirst().orElseThrow();
                assertThat(sources.getItemCount()).isEqualTo(1);
                assertThat(sources.getSelectedItem()).isEqualTo("Command");
                var previews = children(capture).filter(JTextArea.class::isInstance).map(JTextArea.class::cast).toList();
                assertThat(previews).singleElement().satisfies(preview -> {
                    assertThat(preview.getText()).isEqualTo("cd /tmp");
                    assertThat(preview.getFont().getFamily(Locale.ROOT)).isEqualTo("DejaVu Sans Mono");
                });
            });
            app.answer(capture, "Cancel");
            await(() -> !capture.isShowing());
            app.answer(history, "Show in Terminal");
            await(() -> !history.isShowing());
            assertThat(edt(session.terminalPanel::selectedText)).isEqualTo("cd /tmp");
        }
    }

    private static String marker(String value) {
        return "\u001b]133;" + value + "\u0007";
    }
}
