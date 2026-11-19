package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.sftp.SftpInitialDirectory;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;

import cz.auderis.audatty.app.diagnostics.UserDiagnostic;

import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;

import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import cz.auderis.audatty.app.semantic.SessionSemanticSnapshot;
import cz.auderis.audatty.app.semantic.SessionSemanticStateSource;
import cz.auderis.audatty.ssh.SshProtocolDetails;
import net.miginfocom.swing.MigLayout;

import cz.auderis.corusco.swing.command.SwingActionAdapter;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Clock;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.Optional;

/** Live view of a single session, with shell observations separate from its connection identity. */
public final class SessionInspector {
    private SessionInspector() {}

    public static JDialog create(Window owner, String target, SessionSemanticStateSource source,
                          Supplier<Optional<SshProtocolDetails>> sshProtocol, Supplier<Optional<UserDiagnostic>> sftpBlocker, Runnable openManual,
                          Consumer<SessionCurrentDirectory> openSuggested, Font font) {
        var dialog = new JDialog(owner, "Session Inspector");
        var summary = new JTextArea(8, 60);
        var diagnostics = new JTextArea(12, 60);
        Font sized = font.deriveFont(12f);
        for (var area : new JTextArea[] { summary, diagnostics }) {
            area.setEditable(false);
            area.setFont(sized);
        }
        var actions = new SessionInspectorActions(openManual,
                () -> SftpInitialDirectory.suggested(source.snapshot(), Clock.systemUTC().instant()).ifPresent(openSuggested));
        var reviewCommand = SessionInspectorActionsActions.reviewSftpCommand(actions);
        var review = new SwingActionAdapter(reviewCommand, key -> "Review SFTP Directory");
        var manualCommand = SessionInspectorActionsActions.openSftpCommand(actions);
        var manual = new SwingActionAdapter(manualCommand, key -> "Open SFTP…");
        Runnable refresh = () -> {
            var snapshot = source.snapshot();
            String identity = snapshot.identity().map(value -> value.username() + "@" + value.remoteHost()
                    + ":" + value.remotePort()).orElse("Unknown destination");
            String state = snapshot.connectionState().orElse("UNKNOWN");
            boolean connected = "CONNECTED".equals(state);
            String cwd = snapshot.currentDirectory().map(value -> safe(value.path()) + " (" + value.provenance().source()
                    + ", observed " + value.observedAt()
                    + (SftpInitialDirectory.suggested(snapshot, Clock.systemUTC().instant()).isEmpty() ? ", unavailable for SFTP" : "") + ")")
                    .orElse("Unknown");
            String outcome = snapshot.lastExitStatus().map(Object::toString).orElse("Unknown");
            String outcomeSource = snapshot.lastExitStatusProvenance()
                    .map(value -> " (" + value.source() + ", observed " + value.observedAt() + ")").orElse("");
            String text = safe(target) + "\nConnection\n  " + safe(identity) + "  " + state
                    + (connected ? "" : "  (last target)") + "\n\nShell observations\n  Working directory  "
                    + cwd + "\n  Last exit status   " + outcome + outcomeSource;
            replaceIfChanged(summary, text, sized);
            String protocol = sshProtocol.get().map(SessionInspector::protocolText).orElse("");
            replaceIfChanged(diagnostics, protocol + new SessionSemanticDiagnosticsFormatter().format(snapshot), sized);
            var blocker = sftpBlocker.get();
            manualCommand.setEnabled(blocker.isEmpty());
            reviewCommand.setEnabled(blocker.isEmpty() && SftpInitialDirectory.suggested(snapshot, Clock.systemUTC().instant()).isPresent());
            manual.putValue(javax.swing.Action.SHORT_DESCRIPTION, blocker.map(UserDiagnostic::message).orElse("Transfer files for this session."));
        };
        var buttons = new JPanel(new MigLayout("insets 8", "[][]"));
        buttons.add(new JButton(review));
        buttons.add(new JButton(manual));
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

    private static String protocolText(SshProtocolDetails details) {
        var text = new StringBuilder("SSH protocol\n");
        if (!details.serverIdentification().isEmpty()) {
            text.append("  Server  ").append(details.serverIdentification()).append('\n');
        }
        details.algorithms().forEach((label, value) -> text.append("  ").append(label).append("  ").append(value).append('\n'));
        if (!details.advertisedMarkers().isEmpty()) {
            text.append("  Advertised negotiation markers  ").append(String.join(", ", details.advertisedMarkers())).append('\n');
        }
        return text.append('\n').toString();
    }

    private static String safe(String text) {
        return text.replace("\r", "\\r").replace("\n", "\\n");
    }

    private static void replaceIfChanged(JTextArea area, String text, Font font) {
        if (!text.equals(area.getText())) {
            area.setFont(FixedWidthFonts.forText(font, text));
            area.setText(text);
            area.setCaretPosition(0);
        }
    }
}
