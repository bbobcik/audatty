package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.session.CommandRanges;
import cz.auderis.audatty.terminal.core.TerminalTextMatch;
import net.miginfocom.swing.MigLayout;

import javax.swing.AbstractAction;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.KeyStroke;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Searches the retained portions of active terminals without retaining a transcript. */
public final class SessionSearchDialog {
    private static final int MAX_SESSIONS = 32;
    private static final int MAX_LINES = 1_000;
    private static final int MAX_MATCHES = 200;

    record Query(String text, boolean commands, boolean failures) { }

    record Coverage(int eligibleSessions, int searchedSessions, int textLinesScanned, int textSessionsSkipped, boolean limitReached) {
        String summary(int matches) {
            return "%d matches · %d/%d sessions · %d retained lines · %d alternate screens skipped%s"
                    .formatted(matches, searchedSessions, eligibleSessions, textLinesScanned, textSessionsSkipped,
                            limitReached ? " · Search limit reached" : "");
        }

        String description(int matches) {
            return summary(matches) + ". Search covers up to " + MAX_SESSIONS + " sessions, " + MAX_LINES
                    + " lines and " + MAX_MATCHES + " matches.";
        }
    }

    record Match(ActiveSessionNode session, TerminalTextMatch position, long epoch, String description, BooleanSupplier current) {
        @Override public String toString() {
            return session.locationLabel() + " — " + description;
        }
    }

    record Results(List<Match> matches, Coverage coverage) { }

    private SessionSearchDialog() { }

    public static void show(JFrame owner, Supplier<Collection<ActiveSessionNode>> visibleSessions, Predicate<ActiveSessionNode> activate) {
        var dialog = new JDialog(owner, "Find Across Sessions", false);
        var query = new JTextField(26);
        query.getAccessibleContext().setAccessibleName("Search term");
        var commands = new JCheckBox("Command blocks only");
        var failures = new JCheckBox("Recent command failures");
        var status = new JLabel(" ");
        var matches = new DefaultListModel<Match>();
        var list = new JList<>(matches);
        var find = new JButton("Find");
        var open = new JButton("Show Location");
        open.setEnabled(false);
        Supplier<Query> criteria = () -> new Query(query.getText(), commands.isSelected(), failures.isSelected());
        var submitted = new java.util.concurrent.atomic.AtomicReference<Query>();
        Runnable invalidate = () -> {
            if (submitted.getAndSet(null) == null) return;
            matches.clear();
            status.setText("Search again to show locations.");
            status.setToolTipText(null);
            status.getAccessibleContext().setAccessibleDescription(null);
        };
        Runnable search = () -> {
            matches.clear();
            var requested = criteria.get();
            if ((!requested.failures() && requested.text().isBlank()) || requested.text().length() > 128) {
                status.setText("Enter a search term of up to 128 characters.");
                return;
            }
            var results = search(visibleSessions.get(), requested);
            submitted.set(requested);
            matches.addAll(results.matches());
            var coverage = results.coverage();
            status.setText(coverage.summary(matches.size()));
            status.setToolTipText(coverage.description(matches.size()));
            status.getAccessibleContext().setAccessibleDescription(status.getToolTipText());
            if (!matches.isEmpty()) list.setSelectedIndex(0);
        };
        open.addActionListener(event -> {
            Match match = list.getSelectedValue();
            Query reviewed = submitted.get();
            if (match == null || !criteria.get().equals(reviewed) || !visibleSessions.get().contains(match.session())
                    || !isRetained(match, reviewed)) {
                status.setText("The location is no longer retained. Search again.");
                return;
            }
            if (!activate.test(match.session())) {
                status.setText("The session could not be activated. Check the current workspace.");
                return;
            }
            var window = SwingUtilities.getWindowAncestor(match.session().terminalPanel());
            if (window != null) window.validate();
            SwingUtilities.invokeLater(() -> {
                if (!dialog.isShowing() || !criteria.get().equals(reviewed) || !match.session().terminalPanel().isShowing()) return;
                if (match.position() != null && (!isRetained(match, reviewed)
                        || !match.session().terminalPanel().revealTextMatch(match.position()))) {
                    status.setText("The location is no longer retained. Search again.");
                    return;
                }
                dialog.dispose();
            });
        });
        list.addListSelectionListener(event -> open.setEnabled(list.getSelectedValue() != null));
        query.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent event) { invalidate.run(); }
            @Override public void removeUpdate(DocumentEvent event) { invalidate.run(); }
            @Override public void changedUpdate(DocumentEvent event) { invalidate.run(); }
        });
        failures.addActionListener(event -> {
            commands.setEnabled(!failures.isSelected());
            invalidate.run();
        });
        commands.addActionListener(event -> invalidate.run());
        find.addActionListener(event -> search.run());
        query.addActionListener(event -> search.run());
        var close = new JButton("Close");
        close.addActionListener(event -> dialog.dispose());
        list.getAccessibleContext().setAccessibleName("Search results");
        // Enter and double-click on a result do what Show Location does.
        list.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "showLocation");
        list.getActionMap().put("showLocation", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) { open.doClick(0); }
        });
        list.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent event) {
                int index = list.locationToIndex(event.getPoint());
                if (event.getClickCount() == 2 && index >= 0 && list.getCellBounds(index, index).contains(event.getPoint())) {
                    open.doClick(0);
                }
            }
        });
        var view = new JPanel(new MigLayout("insets 10, fill", "[0,grow,fill][]", "[][][grow][][]"));
        view.add(query, "growx");
        view.add(find, "wrap");
        view.add(commands, "span 2, split 2");
        view.add(failures, "wrap");
        view.add(new JScrollPane(list), "span 2, grow, w 660, hmin 180, wrap");
        view.add(status, "span 2, growx, wmin 0, wrap");
        view.add(open, "span 2, split 2, right");
        view.add(close);
        dialog.setContentPane(view);
        HelpSurfaces.attach(dialog, "session.search");
        dialog.getRootPane().registerKeyboardAction(event -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        query.requestFocusInWindow();
    }

    static Results search(Collection<ActiveSessionNode> eligible, Query query) {
        var sessions = eligible.stream().sorted(Comparator.comparingLong(ActiveSessionNode::ordinal)).limit(MAX_SESSIONS).toList();
        var matches = new ArrayList<Match>();
        int scanned = 0;
        int searched = 0;
        int skipped = 0;
        boolean limitReached = eligible.size() > sessions.size();
        for (var session : sessions) {
            if (matches.size() >= MAX_MATCHES) break;
            searched++;
            var screen = session.terminalPanel().screen();
            long epoch = screen.captureEpoch();
            var current = session.coordinator().captureEvidenceTarget();
            boolean identityMatches = session.targetLabel().toLowerCase(Locale.ROOT).contains(query.text().toLowerCase(Locale.ROOT));
            if (!query.failures() && !query.commands() && identityMatches) {
                matches.add(new Match(session, null, epoch, "session name or destination", current));
            }
            if (screen.alternateScreen()) {
                skipped++;
                continue;
            }
            var blocks = query.commands() || query.failures() ? session.coordinator().commandRanges().stream()
                    .filter(CommandRanges.Block::hasOutput).toList() : List.<CommandRanges.Block>of();
            if (query.failures()) {
                if (query.text().isBlank() || identityMatches) addFailures(session, blocks, epoch, current, matches);
                continue;
            }
            int budget = MAX_LINES / Math.max(1, sessions.size());
            long first = screen.firstCapturableLine();
            long line = screen.scrolledLineCount() + screen.size().rows() - 1;
            for (; line >= first && budget > 0 && matches.size() < MAX_MATCHES; line--, budget--) {
                scanned++;
                var hit = screen.findTextInLine(line, query.text()).stream().filter(match ->
                        !query.commands() || blocks.stream().anyMatch(block -> within(block, epoch, match))).findFirst();
                if (hit.isPresent()) matches.add(new Match(session, hit.get(), epoch, "line " + (line + 1), current));
            }
            limitReached |= line >= first;
        }
        return new Results(List.copyOf(matches), new Coverage(eligible.size(), searched, scanned, skipped,
                limitReached || matches.size() == MAX_MATCHES));
    }

    private static void addFailures(ActiveSessionNode session, List<CommandRanges.Block> blocks, long epoch,
                                    BooleanSupplier current, List<Match> matches) {
        long retainedFrom = session.terminalPanel().screen().firstCapturableLine();
        for (var block : blocks.reversed()) {
            if (matches.size() >= MAX_MATCHES) return;
            var anchor = block.command() == null ? block.output() : block.command();
            if (block.exitCode() != null && block.exitCode() != 0 && anchor.epoch() == epoch && anchor.line() >= retainedFrom) {
                var position = new TerminalTextMatch(anchor.line(), anchor.column(), anchor.column());
                matches.add(new Match(session, position, epoch, "exit " + block.exitCode() + " · " + block.completedAt(), current));
            }
        }
    }

    private static boolean isRetained(Match match, Query reviewed) {
        if (!match.current().getAsBoolean()) return false;
        if (match.position() == null) return true;
        var screen = match.session().terminalPanel().screen();
        return screen.captureEpoch() == match.epoch() && !screen.alternateScreen()
                && screen.capturableLineColumns(match.position().line()) > match.position().lastColumn()
                && (reviewed.failures() || screen.findTextInLine(match.position().line(), reviewed.text()).contains(match.position()));
    }

    static boolean within(CommandRanges.Block block, long epoch, TerminalTextMatch match) {
        var start = block.command() == null ? block.output() : block.command();
        var end = block.end();
        return start.epoch() == epoch && end.epoch() == epoch
                && (match.line() > start.line() || (match.line() == start.line() && match.firstColumn() >= start.column()))
                && (match.line() < end.line() || (match.line() == end.line() && match.lastColumn() < end.column()));
    }
}
