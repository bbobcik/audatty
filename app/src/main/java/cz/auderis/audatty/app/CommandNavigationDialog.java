package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.terminal.core.TerminalCapture;
import cz.auderis.audatty.terminal.core.TerminalTextMatch;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ListSelectionModel;
import java.awt.Component;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.stream.IntStream;

/** Navigates marker-backed ranges that can still be resolved in the current screen. */
final class CommandNavigationDialog {
    private CommandNavigationDialog() {}

    static void show(Component owner, ActiveSessionNode session) {
        List<CommandRanges.Block> blocks = session.coordinator.commandRanges();
        String[] labels = IntStream.range(0, blocks.size()).mapToObj(index -> {
            var range = blocks.get(index);
            return "Command " + (index + 1) + "  •  Exit " + (range.exitCode() == null ? "unknown" : range.exitCode())
                    + "  •  " + range.completedAt();
        }).toArray(String[]::new);
        var list = new JList<>(labels);
        list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        list.setVisibleRowCount(10);
        var message = new JLabel(labels.length == 0
                ? "No command ranges. Use manual capture or enable OSC 133 in your shell."
                : "Select one or more command ranges.");
        var reveal = new JButton("Show in Terminal");
        var preview = new JButton("Preview Capture");
        var failures = new JButton("Next Failure");
        var screen = session.terminalPanel.screen();
        var currentAttempt = session.coordinator.captureEvidenceTarget();
        reveal.addActionListener(event -> {
            int selected = list.getSelectedIndex();
            if (selected < 0 || !currentAttempt.getAsBoolean()) {
                message.setText("The session changed. Close this history and open it again.");
                return;
            }
            var block = blocks.get(selected);
            var position = block.command() == null ? block.output() : block.command();
            if (position.epoch() != screen.captureEpoch() || !session.terminalPanel.revealTextMatch(
                    new TerminalTextMatch(position.line(), position.column(), position.column()))) {
                message.setText("This range is no longer available. Select directly in the terminal.");
            } else {
                var dialog = javax.swing.SwingUtilities.getWindowAncestor(reveal);
                if (dialog != null) dialog.dispose();
            }
        });
        failures.addActionListener(event -> {
            for (int offset = 1; offset <= blocks.size(); offset++) {
                int index = Math.floorMod(list.getSelectedIndex() + offset, blocks.size());
                Integer status = blocks.get(index).exitCode();
                if (status != null && status != 0) {
                    list.setSelectedIndex(index);
                    list.ensureIndexIsVisible(index);
                    return;
                }
            }
        });
        preview.addActionListener(event -> {
            int[] indices = list.getSelectedIndices();
            if (indices.length == 0 || !currentAttempt.getAsBoolean()) {
                return;
            }
            var choices = new LinkedHashMap<String, TerminalCapture>();
            var rows = new java.util.ArrayList<TerminalCapture.Row>();
            int cells = 0;
            for (int index : indices) {
                var block = blocks.get(index);
                var output = CommandRanges.sample(screen, block.output(), block.end());
                if (output.isEmpty()) {
                    message.setText("A selected range is no longer available. Select directly in the terminal.");
                    return;
                }
                if (indices.length == 1) {
                    CommandRanges.sample(screen, block.command(), block.output())
                            .ifPresent(value -> choices.put("Command", value));
                    choices.put("Output", output.get());
                    CommandRanges.sample(screen, block.command(), block.end())
                            .ifPresent(value -> choices.put("Command and output", value));
                } else {
                    if (!rows.isEmpty()) {
                        rows.add(new TerminalCapture.Row(List.of(), false));
                    }
                    var value = CommandRanges.sample(screen, block.command(), block.end()).orElse(output.get());
                    rows.addAll(value.rows());
                    cells += value.rows().stream().mapToInt(row -> row.cells().size()).sum();
                    if (rows.size() > 512 || cells > 65_536) {
                        message.setText("Select fewer command blocks.");
                        return;
                    }
                    var last = rows.removeLast();
                    rows.add(new TerminalCapture.Row(last.cells(), false));
                }
            }
            if (indices.length > 1) {
                choices.put("Selected blocks", new TerminalCapture(rows));
            }
            TerminalCaptureDialog.show(owner, session.displayLabel() + " — OSC 133 ranges", choices, false);
        });
        reveal.setEnabled(!blocks.isEmpty());
        preview.setEnabled(!blocks.isEmpty());
        failures.setEnabled(blocks.stream().anyMatch(block -> block.exitCode() != null && block.exitCode() != 0));
        var panel = new JPanel(new MigLayout("insets 8, fill", "[grow]", "[][grow][]"));
        panel.add(message, "wrap");
        panel.add(new JScrollPane(list), "grow, wrap");
        panel.add(reveal, "split 3");
        panel.add(failures);
        panel.add(preview, "wrap");
        ResizableOptionPane.showMessageDialog(owner, panel, "Command History", JOptionPane.PLAIN_MESSAGE);
    }
}
