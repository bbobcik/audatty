package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.semantic.DefaultSessionSemanticModel;
import cz.auderis.audatty.app.semantic.SessionLocalActivityType;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import javax.swing.SwingUtilities;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.LinkedHashMap;
import java.util.Map;

/** Owns the deferred OSC clipboard review and its single pending EDT slot. */
final class SessionClipboardRequests {
    private final DefaultSessionSemanticModel semanticModel;
    private final Supplier<SessionConnectionAttempt> currentAttempt;
    private final org.slf4j.Logger log;
    private volatile TerminalClipboardRequestHandler clipboardRequestHandler = TerminalClipboardRequestHandler.DENY;
    // Keep the slot until the end of any modal event loop.
    private boolean clipboardApprovalPending;

    SessionClipboardRequests(DefaultSessionSemanticModel semanticModel, Supplier<SessionConnectionAttempt> currentAttempt,
                             org.slf4j.Logger log) {
        this.semanticModel = semanticModel;
        this.currentAttempt = currentAttempt;
        this.log = log;
    }

    boolean approvalPending() {
        return clipboardApprovalPending;
    }

    void setHandler(TerminalClipboardRequestHandler clipboardRequestHandler) {
        this.clipboardRequestHandler = clipboardRequestHandler == null
                ? TerminalClipboardRequestHandler.DENY
                : clipboardRequestHandler;
    }

    void requestApproval(TerminalSemanticEvent event) {
        SessionConnectionAttempt attempt = currentAttempt.get();
        if (attempt == null || attempt.terminalSignalled()) {
            return;
        }
        String encodedPayload = event.attributes()
                                     .getOrDefault("encodedPayload", "");
        if (clipboardApprovalPending) {
            recordClipboardRequestActivity("DENY", "clipboard.remote-write.approval-pending",
                    new TerminalClipboardRequest(event.attributes().get("selection"), "", encodedPayload.length()));
            return;
        }
        try {
            String text = new String(Base64.getDecoder()
                                           .decode(encodedPayload), StandardCharsets.UTF_8);
            TerminalClipboardRequest request = new TerminalClipboardRequest(
                    event.attributes()
                         .getOrDefault("selection", ""),
                    text,
                    parseInteger(event.attributes()
                                      .get("encodedBytes")));
            // Never enter a modal Swing loop inside the parser: another attempt may start there.
            clipboardApprovalPending = true;
            SwingUtilities.invokeLater(() -> {
                try {
                    approveClipboardRequest(attempt, request);
                } finally {
                    clipboardApprovalPending = false;
                }
            });
        } catch (IllegalArgumentException exception) {
            recordClipboardRequestActivity(
                    "DENY",
                    "clipboard.remote-write.invalid-base64",
                    new TerminalClipboardRequest(
                            event.attributes()
                                 .getOrDefault("selection", ""),
                            "",
                            parseInteger(event.attributes()
                                              .get("encodedBytes"))));
        }
    }

    private void approveClipboardRequest(SessionConnectionAttempt attempt, TerminalClipboardRequest request) {
        BooleanSupplier isCurrent = () -> attempt == currentAttempt.get() && !attempt.terminalSignalled();
        if (!isCurrent.getAsBoolean()) {
            return;
        }
        boolean approved = clipboardRequestHandler.approve(request, isCurrent);
        if (isCurrent.getAsBoolean()) {
            recordClipboardRequestActivity(
                    approved ? "ALLOW" : "DENY",
                    approved ? "clipboard.remote-write.approved" : "clipboard.remote-write.rejected",
                    request);
        }
    }

    /**
     * Coordinates the sanitized clipboard event helper behavior for the surrounding workflow.
     */
    TerminalSemanticEvent sanitizedEvent(TerminalSemanticEvent event) {
        return TerminalSemanticEvent.clipboardRequest(
                event.payloadBytes(),
                event.attributes()
                     .getOrDefault("selection", ""),
                parseInteger(event.attributes()
                                  .get("encodedBytes")));
    }

    /**
     * Records the record clipboard request activity observation for diagnostics and semantic state.
     */
    private void recordClipboardRequestActivity(String outcome, String reason, TerminalClipboardRequest request) {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("feature", "clipboard");
        attributes.put("outcome", outcome);
        attributes.put("reason", reason);
        attributes.put("selection", request.selection());
        attributes.put("encodedBytes", Integer.toString(request.encodedBytes()));
        attributes.put("characters", Integer.toString(request.characterCount()));
        attributes.put("lines", Integer.toString(request.lineCount()));
        semanticModel.recordLocalActivity(SessionLocalActivityType.POLICY_DECISION, "clipboard-request", attributes);
    }

    private int parseInteger(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            log.trace("Ignoring non-numeric terminal event attribute value={}", value, exception);
            return 0;
        }
    }
}
