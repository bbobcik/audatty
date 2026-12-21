package cz.auderis.audatty.app;

import cz.auderis.audatty.app.mcp.AppMcpProfileAuthority;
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
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            String longCommand = "printf " + "x".repeat(200);
            String stream = "$ " + marker("B") + longCommand + "\r\n" + marker("C") + "visible output\r\n"
                    + marker("D;130") + "$ " + marker("B") + "cd /tmp\r\n" + marker("C") + marker("D;3");
            edt(() -> session.terminalPanel().acceptOutput(stream.getBytes(StandardCharsets.UTF_8)));
            await(() -> session.coordinator().commandRanges().size() == 2);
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
            assertThat(edt(session.terminalPanel()::selectedText)).isEqualTo("cd /tmp");
        }
    }

    @Test
    void sharesOnlyTheReviewedOutputWithTheCurrentController() throws Exception {
        try (var app = new GuiWorkspaceFixture(home, (parameters, size, listener) -> new SshShellSession() {
            @Override public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            @Override public void write(byte[] bytes) { }
            @Override public void resize(TerminalSize size) { }
            @Override public void close() { }
        })) {
            app.open("gateway");
            await(() -> app.sessions().anyMatch(node -> node.status().connectionState() == SshConnectionState.CONNECTED));
            var session = edt(() -> app.sessions().findFirst().orElseThrow());
            var recipient = new cz.auderis.audatty.mcp.api.McpClientIdentity("test agent", true, () -> true);
            var registry = app.factory.mcpSessionRegistry;
            registry.replaceProfiles(java.util.Map.of("gateway",
                    new AppMcpProfileAuthority.Target("internal", "gateway.example.test", 22, "operator",
                            cz.auderis.audatty.settings.McpAccessPreset.CONTROL_AND_PROBES)));
            registry.register(session.id(), "gateway", session.title(), "gateway.example.test", 22, "operator");
            registry.updateTerminalInputTarget(session.id(), session.coordinator());
            assertThat(registry.requestControl(session.id(), recipient).granted()).isTrue();

            String stream = marker("B") + "build\r\n" + marker("C") + "selected output\r\n";
            edt(() -> session.terminalPanel().acceptOutput(stream.getBytes(StandardCharsets.UTF_8)));
            await(() -> session.coordinator().watchedCommandId() != null);
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Command History…").doClick(0));
            var runningHistory = app.dialog("Command History");
            app.answer(runningHistory, "Share Running Command Watch…");
            await(() -> cz.auderis.audatty.app.mcp.McpFixtureAccess.watches(registry).list(session.id(), recipient).size() == 1);
            String operation = cz.auderis.audatty.app.mcp.McpFixtureAccess.watches(registry).list(session.id(), recipient).getFirst();
            String watch = cz.auderis.audatty.app.mcp.McpFixtureAccess.watches(registry).start(session.id(), operation, recipient);
            edt(() -> runningHistory.dispose());
            edt(() -> session.terminalPanel().acceptOutput(marker("D;7").getBytes(StandardCharsets.UTF_8)));
            await(() -> session.coordinator().commandRanges().size() == 1);
            var event = cz.auderis.audatty.app.mcp.McpFixtureAccess.watches(registry).read(watch, 0, recipient).terminalEvent();
            assertThat(event.kind()).isEqualTo(cz.auderis.audatty.mcp.api.McpWatch.Kind.COMPLETED);
            assertThat(event.evidence().operationId()).isEqualTo(operation);
            SwingUtilities.invokeLater(() -> menuItem(app.frame, "Command History…").doClick(0));
            var history = app.dialog("Command History");
            edt(() -> children(history).filter(CommandHistoryTable.class::isInstance)
                    .map(CommandHistoryTable.class::cast).findFirst().orElseThrow().setRowSelectionInterval(0, 0));
            app.answer(history, "Share with Agent…");
            var preview = app.dialog("Share Command Output");
            String shown = edt(() -> children(preview).filter(JTextArea.class::isInstance)
                    .map(JTextArea.class::cast).findFirst().orElseThrow().getText());
            assertThat(shown.stripTrailing()).isEqualTo("selected output");
            assertThat(cz.auderis.audatty.app.mcp.McpFixtureAccess.evidence(registry).list(session.id(), recipient)).isEmpty();
            assertThat(edt(() -> preview.getRootPane().getDefaultButton().getText())).isEqualTo("Cancel");
            app.answer(preview, "Share");
            await(() -> cz.auderis.audatty.app.mcp.McpFixtureAccess.evidence(registry).list(session.id(), recipient).size() == 1);
            var reference = cz.auderis.audatty.app.mcp.McpFixtureAccess.evidence(registry).list(session.id(), recipient).getFirst();
            assertThat(reference.operationId()).isEqualTo(operation);
            assertThat(cz.auderis.audatty.app.mcp.McpFixtureAccess.evidence(registry).read(reference, recipient).text()).isEqualTo(shown);
            app.answer(history, "Show in Terminal");
            await(() -> !history.isShowing());
            assertThat(edt(session.terminalPanel()::selectedText)).isEqualTo("build");
        }
    }

    private static String marker(String value) {
        return "\u001b]133;" + value + "\u0007";
    }
}
