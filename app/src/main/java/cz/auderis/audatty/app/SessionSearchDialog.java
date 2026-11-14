package cz.auderis.audatty.app;

import cz.auderis.audatty.terminal.core.TerminalTextMatch;
import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import java.util.Collection;
import java.util.Comparator;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Searches a bounded portion of operator-visible terminal history without retaining a transcript. */
final class SessionSearchDialog {
    private static final int MAX_SESSIONS = 32;
    private static final int MAX_LINES = 1_000;
    private static final int MAX_MATCHES = 200;

    record Match(ActiveSessionNode session, TerminalTextMatch position, long epoch, String name, String description,
                 BooleanSupplier current) {
        @Override public String toString() {
            return name + " — " + description;
        }
    }

    private SessionSearchDialog() {}

    static void show(JFrame owner, Supplier<Collection<ActiveSessionNode>> visibleSessions,
                     Consumer<ActiveSessionNode> select) {
        var dialog = new JDialog(owner, "Find Across Sessions", false);
        var query = new JTextField(26);
        var commands = new JCheckBox("Command blocks only");
        var failures = new JCheckBox("Recent command failures");
        var status = new JLabel(" ");
        var matches = new DefaultListModel<Match>();
        var list = new JList<>(matches);
        var find = new JButton("Find");
        var open = new JButton("Show Location");
        open.setEnabled(false);
        Runnable search = () -> {
            matches.clear();
            String text = query.getText();
            boolean failureSearch = failures.isSelected();
            boolean commandSearch = commands.isSelected();
            if ((!failureSearch && text.isBlank()) || text.length() > 128) {
                status.setText("Enter a search term of up to 128 characters.");
                return;
            }
            var sessions = visibleSessions.get().stream().sorted(Comparator.comparingLong(ActiveSessionNode::ordinal)).limit(MAX_SESSIONS).toList();
            int left = MAX_LINES;
            for (ActiveSessionNode session : sessions) {
                var screen = session.terminalPanel.screen();
                String name = session.coordinator.semanticStateSource().snapshot().identity()
                        .map(value -> session.displayLabel() + " (" + value.username() + "@" + value.remoteHost() + ":" + value.remotePort() + ")")
                        .orElseGet(session::displayLabel);
                var current = session.coordinator.captureEvidenceTarget();
                if (!failureSearch && !commandSearch
                        && name.toLowerCase(java.util.Locale.ROOT).contains(text.toLowerCase(java.util.Locale.ROOT))
                        && matches.size() < MAX_MATCHES) {
                    matches.addElement(new Match(session, null, screen.captureEpoch(), name, "profile name", current));
                }
                if (screen.alternateScreen()) {
                    continue;
                }
                var blocks = commandSearch || failureSearch ? session.coordinator.commandRanges() : java.util.List.<CommandRanges.Block>of();
                if (failureSearch) {
                    if (!text.isBlank() && !name.toLowerCase(java.util.Locale.ROOT).contains(text.toLowerCase(java.util.Locale.ROOT))) {
                        continue;
                    }
                    for (var block : blocks.reversed()) {
                        if (matches.size() >= MAX_MATCHES) {
                            break;
                        }
                        var anchor = block.command() == null ? block.output() : block.command();
                        if (block.exitCode() != null && block.exitCode() != 0 && anchor.epoch() == screen.captureEpoch()
                                && anchor.line() >= screen.firstCapturableLine()) {
                            var position = new TerminalTextMatch(anchor.line(), anchor.column(), anchor.column());
                            matches.addElement(new Match(session, position, anchor.epoch(), name,
                                    "exit " + block.exitCode() + " • " + block.completedAt(), current));
                        }
                    }
                    continue;
                }
                int budget = Math.min(left, MAX_LINES / Math.max(1, sessions.size()));
                for (long line = screen.scrolledLineCount() + screen.size().rows() - 1;
                     line >= screen.firstCapturableLine() && budget > 0 && matches.size() < MAX_MATCHES; line--, budget--, left--) {
                    var lineMatches = screen.findTextInLine(line, text);
                    var located = lineMatches.stream().filter(match -> !commandSearch || blocks.stream()
                            .anyMatch(block -> within(block, screen.captureEpoch(), match))).findFirst();
                    if (located.isPresent()) {
                        matches.addElement(new Match(session, located.get(), screen.captureEpoch(), name, "line " + (line + 1), current));
                    }
                }
            }
            status.setText(matches.size() + (failureSearch ? " retained nonzero exits reported by the shell."
                    : commandSearch ? " matches in retained command blocks." : " matches in recent retained lines and session names."));
            if (!matches.isEmpty()) {
                list.setSelectedIndex(0);
            }
        };
        open.addActionListener(event -> {
            Match match = list.getSelectedValue();
            if (match == null || !visibleSessions.get().contains(match.session()) || !match.current().getAsBoolean()) {
                status.setText("The session is no longer available.");
                return;
            }
            var screen = match.session().terminalPanel.screen();
            if (match.position() != null && (screen.captureEpoch() != match.epoch() || screen.alternateScreen()
                    || match.position().line() < screen.firstCapturableLine()
                    || (!failures.isSelected() && !screen.findTextInLine(match.position().line(), query.getText()).contains(match.position())))) {
                status.setText("The match is no longer retained. Search again.");
                return;
            }
            select.accept(match.session());
            if (match.position() != null) {
                match.session().terminalPanel.revealTextMatch(match.position());
            }
        });
        list.addListSelectionListener(event -> open.setEnabled(list.getSelectedValue() != null));
        failures.addActionListener(event -> {
            commands.setEnabled(!failures.isSelected());
            search.run();
        });
        commands.addActionListener(event -> search.run());
        find.addActionListener(event -> search.run());
        query.addActionListener(event -> search.run());
        var view = new JPanel(new MigLayout("insets 10, fill", "[grow][][]", "[][][grow][]"));
        view.add(query, "growx");
        view.add(find);
        view.add(open, "wrap");
        view.add(commands, "span 3, split 2");
        view.add(failures, "wrap");
        view.add(new JScrollPane(list), "span 3, grow, hmin 180, wrap");
        view.add(status, "span 3, growx");
        dialog.setContentPane(view);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        query.requestFocusInWindow();
    }

    static boolean within(CommandRanges.Block block, long epoch, TerminalTextMatch match) {
        var start = block.command() == null ? block.output() : block.command();
        var end = block.end();
        return start.epoch() == epoch && end.epoch() == epoch
                && (match.line() > start.line() || (match.line() == start.line() && match.firstColumn() >= start.column()))
                && (match.line() < end.line() || (match.line() == end.line() && match.lastColumn() < end.column()));
    }
}
