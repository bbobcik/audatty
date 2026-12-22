package cz.auderis.audatty.app.gui.session;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.session.TerminalClipboardRequest;
import cz.auderis.audatty.terminal.swing.TerminalHyperlinkActivation;
import org.slf4j.Logger;

import javax.swing.JDialog;
import javax.swing.JOptionPane;
import java.awt.Desktop;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/** Reviews remote terminal requests against the session that produced them. */
public final class RemoteTerminalRequests {
    public interface Diagnostics {
        void report(Window owner, String operation, String reason, String recovery);
    }

    private final Predicate<ActiveSessionNode> liveSession;
    private final BiConsumer<ActiveSessionNode, JDialog> prompt;
    private final Diagnostics diagnostics;
    private final Logger log;

    public RemoteTerminalRequests(Predicate<ActiveSessionNode> liveSession, BiConsumer<ActiveSessionNode, JDialog> prompt,
                           Diagnostics diagnostics, Logger log) {
        this.liveSession = liveSession;
        this.prompt = prompt;
        this.diagnostics = diagnostics;
        this.log = log;
    }

    /**
     * Returns whether activate hyperlink is true for the current state.
     */
    public boolean activateHyperlink(Window frame, ActiveSessionNode session, TerminalHyperlinkActivation activation) {
        var coordinator = session.coordinator();
        var current = coordinator.captureInputTarget();
        if (!current.getAsBoolean() || !activation.stillVisible().getAsBoolean()) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.target.changed", activation);
            diagnostics.report(frame, "Open Link", "HYPERLINK_TARGET_CHANGED",
                    "The displayed link or connection changed. Select it again.");
            return true;
        }
        Optional<URI> uri = hyperlinkUri(activation.uri());
        if (uri.isEmpty()) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.uri.invalid", activation);
            diagnostics.report(frame, "Open Link", "HYPERLINK_URI_INVALID", "Choose a valid HTTP or HTTPS link.");
            return true;
        }
        var destination = new javax.swing.JTextField(uri.get().toString(), 42);
        destination.setEditable(false);
        Object[] options = {"Open Link", "Cancel"};
        var prompt = new JOptionPane(HelpSurfaces.withHelp(new Object[]{"Open this link in your browser?", session.targetLabel(), destination}, "terminal.requests"),
                JOptionPane.QUESTION_MESSAGE, JOptionPane.DEFAULT_OPTION, null, options, options[1]);
        this.prompt.accept(session, ResizableOptionPane.createDialog(prompt, frame, "Open Link"));
        if (!options[0].equals(prompt.getValue())) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.open.cancelled", activation);
            log.debug("Hyperlink review cancelled");
            return true;
        }
        if (!current.getAsBoolean() || !liveSession.test(session) || !activation.stillVisible().getAsBoolean()) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.target.changed", activation);
            diagnostics.report(frame, "Open Link", "HYPERLINK_TARGET_CHANGED",
                    "The displayed link or connection changed. Select it again.");
            return true;
        }
        try {
            Desktop.getDesktop()
                   .browse(uri.get());
            coordinator.recordHyperlinkActivation("ALLOW", "hyperlink.opened", activation);
            log.info("Hyperlink opened");
        } catch (IOException | UnsupportedOperationException | SecurityException exception) {
            coordinator.recordHyperlinkActivation("DENY", "hyperlink.open.failed", activation);
            diagnostics.report(frame, "Open Link", "HYPERLINK_OPEN_FAILED",
                    "Check the default browser and try opening the link again.");
        }
        return true;
    }

    /**
     * Returns whether approve clipboard request is true for the current state.
     */
    public boolean approveClipboardRequest(Window frame, ActiveSessionNode session, TerminalClipboardRequest request,
                                            BooleanSupplier isCurrent) {
        String preview = request.text()
                                .length() > 500 ? request.text()
                                                         .substring(0, 500) + "\n..." : request.text();
        Object[] options = {"Allow", "Deny"};
        JOptionPane pane = new JOptionPane(
                HelpSurfaces.withHelp(/* language=text */ """
                        Allow remote application to write the local clipboard?

                        Selection: %s
                        Characters: %d
                        Lines: %d

                        %s""".formatted(request.selection()
                                               .isBlank() ? "default" : request.selection(), request.characterCount(), request.lineCount(),
                        preview), "terminal.requests"), JOptionPane.WARNING_MESSAGE, JOptionPane.DEFAULT_OPTION, null, options, options[1]);
        prompt.accept(session, ResizableOptionPane.createDialog(pane, frame, "Remote Clipboard Request"));
        if (!options[0].equals(pane.getValue())
                || !liveSession.test(session) || !isCurrent.getAsBoolean()) {
            log.info("OSC 52 clipboard request denied selection={} characterCount={}", request.selection(), request.characterCount());
            return false;
        }
        Toolkit.getDefaultToolkit()
               .getSystemClipboard()
               .setContents(new StringSelection(request.text()), null);
        log.info("OSC 52 clipboard request accepted selection={} characterCount={}", request.selection(), request.characterCount());
        return true;
    }

    /**
     * Coordinates the hyperlink uri helper behavior for the surrounding workflow.
     */
    private Optional<URI> hyperlinkUri(String rawUri) {
        if (rawUri == null || rawUri.isBlank()) {
            return Optional.empty();
        }
        try {
            URI uri = new URI(rawUri);
            String scheme = uri.getScheme();
            if (scheme == null || uri.getHost() == null || uri.getUserInfo() != null
                    || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                return Optional.empty();
            }
            return Optional.of(uri);
        } catch (URISyntaxException exception) {
            return Optional.empty();
        }
    }

}
