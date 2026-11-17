package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.policy.SessionPolicyContext;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyDecision;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyOutcome;
import cz.auderis.audatty.app.policy.TerminalFeaturePolicyService;
import cz.auderis.audatty.app.semantic.DefaultSessionSemanticModel;
import cz.auderis.audatty.app.semantic.SessionLocalActivityType;
import cz.auderis.audatty.app.sftp.SftpTransferActivity;
import cz.auderis.audatty.terminal.core.ShellTimeoutSignal;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import cz.auderis.audatty.terminal.core.TerminalSemanticEventType;
import cz.auderis.audatty.terminal.swing.TerminalHyperlinkActivation;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Interprets terminal events and records their policy and activity metadata. */
final class SessionSemanticEvents {
    private final TerminalPanel terminalPanel;
    private final DefaultSessionSemanticModel semanticModel;
    private final SessionCommandTracking commands;
    private final SessionClipboardRequests clipboardRequests;
    private final TerminalFeaturePolicyService terminalFeaturePolicyService;
    private final SessionAttentionWatch attentionWatch;
    private final BooleanSupplier connected;
    private final Supplier<ShellTimeoutProtection> currentProtection;
    private final Runnable promptChanged;

    SessionSemanticEvents(TerminalPanel terminalPanel, DefaultSessionSemanticModel semanticModel,
                          SessionCommandTracking commands, SessionClipboardRequests clipboardRequests,
                          TerminalFeaturePolicyService terminalFeaturePolicyService, SessionAttentionWatch attentionWatch,
                          BooleanSupplier connected, Supplier<ShellTimeoutProtection> currentProtection,
                          Runnable promptChanged) {
        this.terminalPanel = terminalPanel;
        this.semanticModel = semanticModel;
        this.commands = commands;
        this.clipboardRequests = clipboardRequests;
        this.terminalFeaturePolicyService = terminalFeaturePolicyService;
        this.attentionWatch = attentionWatch;
        this.connected = connected;
        this.currentProtection = currentProtection;
        this.promptChanged = promptChanged;
    }

    void handleTerminalSemanticEvent(TerminalSemanticEvent event) {
        if (event.type() == TerminalSemanticEventType.NOTIFICATION_REQUEST) {
            attentionWatch.explicitNotification();
            return;
        }
        if (event.type() == TerminalSemanticEventType.SHELL_TIMEOUT) {
            if (connected.getAsBoolean()) {
                var signal = ShellTimeoutSignal.fromEvent(event);
                if (!signal.direct() || !terminalPanel.alternateScreen()) {
                    var protection = currentProtection.get();
                    if (protection != null) protection.onSignal(signal);
                }
            }
            return;
        }
        if (event.type() == TerminalSemanticEventType.SHELL_INTEGRATION_MARKER
                || event.type() == TerminalSemanticEventType.CURRENT_DIRECTORY) {
            promptChanged.run();
        }
        if (event.type() == TerminalSemanticEventType.SHELL_INTEGRATION_MARKER) {
            commands.observe(event);
        }
        if (event.type() == TerminalSemanticEventType.CLIPBOARD_REQUEST) {
            TerminalSemanticEvent sanitizedEvent = clipboardRequests.sanitizedEvent(event);
            semanticModel.acceptTerminalEvent(sanitizedEvent);
            SessionPolicyContext context = SessionPolicyContext.from(semanticModel.snapshot());
            TerminalFeaturePolicyDecision decision = terminalFeaturePolicyService.decideClipboardRequest(sanitizedEvent, context);
            recordPolicyDecision(decision, sanitizedEvent, context);
            if (decision.outcome() == TerminalFeaturePolicyOutcome.ALLOW) {
                clipboardRequests.requestApproval(event);
            }
        } else if (event.type() == TerminalSemanticEventType.HYPERLINK) {
            semanticModel.acceptTerminalEvent(event);
            SessionPolicyContext context = SessionPolicyContext.from(semanticModel.snapshot());
            recordPolicyDecision(terminalFeaturePolicyService.decideHyperlink(event, context), event, context);
        } else {
            semanticModel.acceptTerminalEvent(event);
        }
    }

    void recordSftpTransferActivity(SftpTransferActivity activity) {
        if (activity == null) {
            return;
        }
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("direction", activity.direction());
        attributes.put("status", activity.status());
        attributes.put("overwrite", Boolean.toString(activity.overwrite()));
        attributes.put("transferredBytes", Long.toString(activity.transferredBytes()));
        attributes.put("totalBytes", Long.toString(activity.totalBytes()));
        semanticModel.recordLocalActivity(SessionLocalActivityType.SFTP_TRANSFER, "sftp-transfer", attributes);
    }

    /**
     * Records the record hyperlink activation observation for diagnostics and semantic state.
     */
    void recordHyperlinkActivation(String outcome, String reason, TerminalHyperlinkActivation activation) {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("feature", "hyperlink");
        attributes.put("outcome", outcome == null ? "" : outcome);
        attributes.put("reason", reason == null ? "" : reason);
        attributes.put("scheme", hyperlinkScheme(activation));
        attributes.put("column", activation == null ? "-1" : Integer.toString(activation.column()));
        attributes.put("row", activation == null ? "-1" : Integer.toString(activation.row()));
        semanticModel.recordLocalActivity(SessionLocalActivityType.POLICY_DECISION, "hyperlink-activation", attributes);
    }

    /**
     * Coordinates the hyperlink scheme helper behavior for the surrounding workflow.
     */
    private String hyperlinkScheme(TerminalHyperlinkActivation activation) {
        if (activation == null || activation.uri()
                                            .isBlank()) {
            return "";
        }
        int delimiter = activation.uri()
                                  .indexOf(':');
        if (delimiter <= 0) {
            return "";
        }
        return activation.uri()
                         .substring(0, delimiter)
                         .toLowerCase(java.util.Locale.ROOT);
    }

    Map<String, String> pasteActivityAttributes(cz.auderis.audatty.terminal.swing.TerminalPasteActivity activity) {
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("outcome", activity.outcome()
                                          .name());
        attributes.put("action", activity.selectedAction()
                                         .map(Enum::name)
                                         .orElse(""));
        attributes.put("reason", activity.reason());
        attributes.put("originalCharacters", Integer.toString(activity.originalCharacterCount()));
        attributes.put("emittedCharacters", Integer.toString(activity.emittedCharacterCount()));
        attributes.put("originalLines", Integer.toString(activity.originalLineCount()));
        attributes.put("emittedLines", Integer.toString(activity.emittedLineCount()));
        attributes.put("bracketedPaste", Boolean.toString(activity.bracketedPaste()));
        attributes.put("findings", String.join(",", activity.findingCodes()));
        return attributes;
    }

    private void recordPolicyDecision(
            TerminalFeaturePolicyDecision decision,
            TerminalSemanticEvent event,
            SessionPolicyContext context
    ) {
        SessionPolicyContext policyContext = context == null ? SessionPolicyContext.unknown() : context;
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("feature", decision.feature());
        attributes.put("outcome", decision.outcome()
                                          .name());
        attributes.put("reason", decision.reason());
        attributes.put("sessionId", policyContext.sessionId()
                                                 .orElse(""));
        attributes.put("savedServerId", policyContext.savedServerId()
                                                     .orElse(""));
        attributes.put("connectionState", policyContext.connectionState()
                                                       .orElse(""));
        attributes.put("shellState", policyContext.shellState()
                                                  .name());
        attributes.put("currentDirectoryHostMismatch", Boolean.toString(policyContext.currentDirectoryHostMismatch()));
        attributes.put("eventType", event.type()
                                         .name());
        if (event.type() == TerminalSemanticEventType.CLIPBOARD_REQUEST) {
            attributes.put("selection", event.attributes()
                                             .getOrDefault("selection", ""));
            attributes.put("encodedBytes", event.attributes()
                                                .getOrDefault("encodedBytes", "0"));
        } else if (event.type() == TerminalSemanticEventType.HYPERLINK) {
            attributes.put("active", event.attributes()
                                          .getOrDefault("active", "false"));
        }
        semanticModel.recordLocalActivity(SessionLocalActivityType.POLICY_DECISION, "terminal-policy", attributes);
    }

}
