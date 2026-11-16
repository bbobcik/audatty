package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.CommandHistorySettings;
import cz.auderis.audatty.terminal.core.TerminalCapture;
import net.miginfocom.swing.MigLayout;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.Component;
import java.awt.Font;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/** Navigates marker-backed ranges that can still be resolved in the current screen. */
final class CommandNavigationDialog {
    private static final Logger LOG = LoggerFactory.getLogger(CommandNavigationDialog.class);

    private enum Failure {
        SESSION_CHANGED("The session changed. Close this history and open it again."),
        BLOCK_UNAVAILABLE("A selected range is no longer available. Select directly in the terminal."),
        CAPTURE_TOO_LARGE("The capture is too large. Select fewer command blocks.");

        private final String guidance;

        Failure(String guidance) {
            this.guidance = guidance;
        }
    }

    private CommandNavigationDialog() {}

    static void show(Component owner, ActiveSessionNode session, CommandHistorySettings settings, Font font) {
        var blocks = session.coordinator.commandRanges();
        var currentAttempt = session.coordinator.captureEvidenceTarget();
        var table = new CommandHistoryTable(blocks, session.terminalPanel.screen(), currentAttempt, settings,
                Clock.systemDefaultZone(), Locale.getDefault(Locale.Category.FORMAT));
        var message = new JLabel(blocks.isEmpty()
                ? "No command ranges. Enable OSC 133 shell integration or use manual capture."
                : "Select commands to reveal or preview their terminal ranges.");
        var reveal = new JButton("Show in Terminal");
        var preview = new JButton("Preview Capture");
        var failures = new JButton("Next Failure");
        reveal.setEnabled(false);
        preview.setEnabled(false);
        failures.setEnabled(blocks.stream().anyMatch(CommandNavigationDialog::failed));
        table.getSelectionModel().addListSelectionListener(event -> {
            boolean hasSelection = table.getSelectedRow() >= 0;
            reveal.setEnabled(hasSelection);
            preview.setEnabled(hasSelection);
        });
        reveal.addActionListener(event -> revealCommand(session, currentAttempt, table, reveal, message));
        failures.addActionListener(event -> selectNextFailure(table));
        preview.addActionListener(event -> {
            if (currentAttempt.getAsBoolean()) {
                previewCapture(owner, session, table, message, font);
            } else {
                report(message, Failure.SESSION_CHANGED);
            }
        });
        var panel = new JPanel(new MigLayout("insets 8, fill", "[grow]", "[][grow][]"));
        panel.add(message, "wrap");
        panel.add(new JScrollPane(table), "grow, wrap");
        panel.add(reveal, "split 3");
        panel.add(failures);
        panel.add(preview, "wrap");
        var refresh = new Timer(1_000, event -> table.repaint());
        refresh.start();
        try {
            ResizableOptionPane.showMessageDialog(owner, panel, "Command History", JOptionPane.PLAIN_MESSAGE);
        } finally {
            refresh.stop();
        }
    }

    private static boolean failed(CommandRanges.Block block) {
        return block.exitCode() != null && block.exitCode() != 0;
    }

    private static void revealCommand(ActiveSessionNode session, BooleanSupplier currentAttempt, CommandHistoryTable table,
                                      Component button, JLabel message) {
        if (!currentAttempt.getAsBoolean()) {
            report(message, Failure.SESSION_CHANGED);
            return;
        }
        var block = table.blockAt(table.getSelectedRow());
        if (CommandRanges.revealMatch(session.terminalPanel.screen(), block)
                .filter(session.terminalPanel::revealTextMatch).isEmpty()) {
            report(message, Failure.BLOCK_UNAVAILABLE);
            return;
        }
        var dialog = SwingUtilities.getWindowAncestor(button);
        if (dialog != null) {
            dialog.dispose();
        }
    }

    private static void selectNextFailure(CommandHistoryTable table) {
        int count = table.getRowCount();
        for (int offset = 1; offset <= count; offset++) {
            int row = Math.floorMod(table.getSelectedRow() + offset, count);
            if (failed(table.blockAt(row))) {
                table.setRowSelectionInterval(row, row);
                table.scrollRectToVisible(table.getCellRect(row, 0, true));
                return;
            }
        }
    }

    private static void previewCapture(Component owner, ActiveSessionNode session, CommandHistoryTable table, JLabel message,
                                       Font font) {
        var screen = session.terminalPanel.screen();
        int[] indices = table.getSelectedRows();
        var choices = new LinkedHashMap<String, TerminalCapture>();
        var rows = new ArrayList<TerminalCapture.Row>();
        int cells = 0;
        for (int index : indices) {
            var block = table.blockAt(index);
            var output = CommandRanges.sample(screen, block.output(), block.end());
            if (block.hasOutput() && output.isEmpty()) {
                report(message, Failure.BLOCK_UNAVAILABLE);
                return;
            }
            if (indices.length == 1) {
                var command = CommandRanges.sample(screen, block.command(), block.output());
                command.ifPresent(value -> choices.put("Command", value));
                output.ifPresent(value -> choices.put("Output", value));
                if (command.isPresent() && output.isPresent()) {
                    CommandRanges.sample(screen, block.command(), block.end())
                            .ifPresent(value -> choices.put("Command and output", value));
                }
            } else {
                var combined = CommandRanges.sample(screen, block.command(), block.end()).or(() -> output);
                if (combined.isEmpty()) {
                    report(message, Failure.BLOCK_UNAVAILABLE);
                    return;
                }
                if (!rows.isEmpty()) {
                    rows.add(new TerminalCapture.Row(List.of(), false));
                }
                var capture = combined.orElseThrow();
                rows.addAll(capture.rows());
                cells += capture.rows().stream().mapToInt(row -> row.cells().size()).sum();
                if (rows.size() > 512 || cells > 65_536) {
                    report(message, Failure.CAPTURE_TOO_LARGE);
                    return;
                }
                var last = rows.removeLast();
                rows.add(new TerminalCapture.Row(last.cells(), false));
            }
        }
        if (indices.length > 1) {
            choices.put("Selected blocks", new TerminalCapture(rows));
        }
        if (choices.isEmpty()) {
            report(message, Failure.BLOCK_UNAVAILABLE);
            return;
        }
        TerminalCaptureDialog.show(owner, session.displayLabel() + " — OSC 133 ranges", choices, false, font);
    }

    private static void report(JLabel message, Failure failure) {
        message.setText(OperationDiagnostics.report(LOG, "Command history", failure.name(), failure.guidance));
    }
}
