package cz.auderis.audatty.app;

import cz.auderis.audatty.terminal.core.TerminalTextMatch;
import net.miginfocom.swing.MigLayout;

import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import java.util.Collection;
import java.util.Comparator;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Searches a bounded portion of operator-visible terminal history without retaining a transcript. */
final class SessionSearchDialog {
    private static final int MAX_SESSIONS = 32;
    private static final int MAX_LINES = 1_000;
    private static final int MAX_MATCHES = 200;

    record Match(ActiveSessionNode session, TerminalTextMatch position, long epoch, String name) {
        @Override public String toString() {
            return name + (position == null ? " — profile name" : " — line " + (position.line() + 1));
        }
    }

    private SessionSearchDialog() {}

    static void show(JFrame owner, Supplier<Collection<ActiveSessionNode>> visibleSessions,
                     Consumer<ActiveSessionNode> select) {
        var dialog = new JDialog(owner, "Find Across Sessions", false);
        var query = new JTextField(26);
        var status = new JLabel(" ");
        var matches = new DefaultListModel<Match>();
        var list = new JList<>(matches);
        var find = new JButton("Find");
        var open = new JButton("Show Location");
        open.setEnabled(false);
        Runnable search = () -> {
            matches.clear();
            String text = query.getText();
            if (text.isBlank() || text.length() > 128) {
                status.setText("Enter a search term of up to 128 characters.");
                return;
            }
            var sessions = visibleSessions.get().stream().sorted(Comparator.comparing(session -> session.title)).limit(MAX_SESSIONS).toList();
            int left = MAX_LINES;
            for (ActiveSessionNode session : sessions) {
                var screen = session.terminalPanel.screen();
                String name = session.coordinator.semanticStateSource().snapshot().identity()
                        .map(value -> session.title + " (" + value.username() + "@" + value.remoteHost() + ":" + value.remotePort() + ")")
                        .orElse(session.title);
                if (name.toLowerCase(java.util.Locale.ROOT).contains(text.toLowerCase(java.util.Locale.ROOT))
                        && matches.size() < MAX_MATCHES) {
                    matches.addElement(new Match(session, null, screen.captureEpoch(), name));
                }
                if (screen.alternateScreen()) {
                    continue;
                }
                int budget = Math.min(left, MAX_LINES / Math.max(1, sessions.size()));
                for (long line = screen.scrolledLineCount() + screen.size().rows() - 1;
                     line >= screen.firstCapturableLine() && budget > 0 && matches.size() < MAX_MATCHES; line--, budget--, left--) {
                    var lineMatches = screen.findTextInLine(line, text);
                    if (!lineMatches.isEmpty()) {
                        matches.addElement(new Match(session, lineMatches.getFirst(), screen.captureEpoch(), name));
                    }
                }
            }
            status.setText(matches.size() + " matches in recent retained lines and session names.");
            if (!matches.isEmpty()) {
                list.setSelectedIndex(0);
            }
        };
        open.addActionListener(event -> {
            Match match = list.getSelectedValue();
            if (match == null || !visibleSessions.get().contains(match.session())) {
                status.setText("The session is no longer available.");
                return;
            }
            var screen = match.session().terminalPanel.screen();
            if (match.position() != null && (screen.captureEpoch() != match.epoch()
                    || !screen.findTextInLine(match.position().line(), query.getText()).contains(match.position()))) {
                status.setText("The match is no longer retained. Search again.");
                return;
            }
            select.accept(match.session());
            if (match.position() != null) {
                match.session().terminalPanel.revealTextMatch(match.position());
            }
        });
        list.addListSelectionListener(event -> open.setEnabled(list.getSelectedValue() != null));
        find.addActionListener(event -> search.run());
        query.addActionListener(event -> search.run());
        var view = new JPanel(new MigLayout("insets 10, fill", "[grow][][]", "[][grow][]"));
        view.add(query, "growx");
        view.add(find);
        view.add(open, "wrap");
        view.add(new JScrollPane(list), "span 3, grow, hmin 180, wrap");
        view.add(status, "span 3, growx");
        dialog.setContentPane(view);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        query.requestFocusInWindow();
    }
}
