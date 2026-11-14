package cz.auderis.audatty.app;

import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.app.semantic.SessionSemanticSnapshot;
import cz.auderis.audatty.app.semantic.SessionSemanticStateSource;
import net.miginfocom.swing.MigLayout;

import cz.auderis.corusco.swing.command.SwingActionAdapter;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.function.Consumer;

/** Live view of a single session, with shell observations separate from its connection identity. */
final class SessionInspector {
    private static final Duration MAX_DIRECTORY_AGE = Duration.ofMinutes(15);

    private SessionInspector() {}

    static JDialog create(JFrame owner, SessionSemanticStateSource source, Runnable openManual,
                          Consumer<SessionCurrentDirectory> openSuggested) {
        var dialog = new JDialog(owner, "Session Inspector", false);
        var summary = new JTextArea(8, 60);
        var diagnostics = new JTextArea(12, 60);
        for (var area : new JTextArea[] { summary, diagnostics }) {
            area.setEditable(false);
            area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        }
        var actions = new SessionInspectorActions(openManual,
                () -> suggested(source.snapshot(), Clock.systemUTC().instant()).ifPresent(openSuggested));
        var reviewCommand = SessionInspectorActionsActions.reviewSftpCommand(actions);
        var review = new SwingActionAdapter(reviewCommand, key -> "Review SFTP Directory");
        Runnable refresh = () -> {
            var snapshot = source.snapshot();
            String identity = snapshot.identity().map(value -> value.username() + "@" + value.remoteHost()
                    + ":" + value.remotePort()).orElse("Unknown destination");
            String state = snapshot.connectionState().orElse("UNKNOWN");
            boolean connected = "CONNECTED".equals(state);
            String cwd = snapshot.currentDirectory().map(value -> safe(value.path()) + " (" + value.provenance().source()
                    + ", observed " + value.observedAt() + (value.hostMismatch() ? ", host mismatch" : "")
                    + (suggested(snapshot, Clock.systemUTC().instant()).isEmpty() ? ", unavailable for SFTP" : "") + ")")
                    .orElse("Unknown");
            String outcome = snapshot.lastExitStatus().map(Object::toString).orElse("Unknown");
            String outcomeSource = snapshot.lastExitStatusProvenance()
                    .map(value -> " (" + value.source() + ", observed " + value.observedAt() + ")").orElse("");
            String text = "Connection\n  " + safe(identity) + "  " + state
                    + (connected ? "" : "  (last target)") + "\n\nShell observations\n  Working directory  "
                    + cwd + "\n  Last exit status   " + outcome + outcomeSource;
            replaceIfChanged(summary, text);
            replaceIfChanged(diagnostics, new SessionSemanticDiagnosticsFormatter().format(snapshot));
            reviewCommand.setEnabled(suggested(snapshot, Clock.systemUTC().instant()).isPresent());
        };
        var buttons = new JPanel(new MigLayout("insets 8", "[][]"));
        buttons.add(new JButton(review));
        buttons.add(new JButton(new SwingActionAdapter(
                SessionInspectorActionsActions.openSftpCommand(actions), key -> "Open SFTP")));
        dialog.add(new JScrollPane(summary), BorderLayout.NORTH);
        dialog.add(new JScrollPane(diagnostics), BorderLayout.CENTER);
        dialog.add(buttons, BorderLayout.SOUTH);
        var timer = new Timer(750, event -> refresh.run());
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowOpened(WindowEvent event) { timer.start(); }
            @Override public void windowClosed(WindowEvent event) { timer.stop(); }
        });
        refresh.run();
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        return dialog;
    }

    static Optional<SessionCurrentDirectory> suggested(SessionSemanticSnapshot snapshot, Instant now) {
        if (snapshot.connectionState().filter("CONNECTED"::equals).isEmpty()) {
            return Optional.empty();
        }
        return snapshot.currentDirectory().filter(value -> !value.hostMismatch()
                && !value.host().isBlank() && !value.expectedHost().isBlank() && !value.path().isBlank()
                && !value.observedAt().isAfter(now) && Duration.between(value.observedAt(), now).compareTo(MAX_DIRECTORY_AGE) < 0);
    }

    static boolean confirmDirectory(JFrame owner, String session, SessionCurrentDirectory directory) {
        var description = new JTextArea("Open SFTP for " + safe(session) + " at the shell-reported directory\n"
                + safe(directory.path()), 4, 52);
        description.setEditable(false);
        Object[] choices = { "Open SFTP", "Cancel" };
        return JOptionPane.showOptionDialog(owner, new JScrollPane(description), "Review SFTP Directory",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[1]) == 0;
    }

    private static String safe(String text) {
        return text.replace("\r", "\\r").replace("\n", "\\n");
    }

    private static void replaceIfChanged(JTextArea area, String text) {
        if (!text.equals(area.getText())) {
            area.setText(text);
            area.setCaretPosition(0);
        }
    }
}
