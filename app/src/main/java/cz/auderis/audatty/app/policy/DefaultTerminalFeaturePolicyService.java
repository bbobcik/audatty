package cz.auderis.audatty.app.policy;

import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicy;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicyContext;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicyDecision;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

/**
 * Provides default terminal feature policy service behavior for terminal policy code.
 */

@Slf4j
public final class DefaultTerminalFeaturePolicyService implements TerminalFeaturePolicyService {

    /**
     * {@inheritDoc}
     */
    @Override
    public TerminalPastePolicyDecision decidePaste(TerminalPastePolicyContext context) {
        TerminalPastePolicyDecision decision = decide(context);
        log.info(
                "Terminal feature policy decision feature=paste outcome={} reason={} characters={} lines={} bracketed={} findings={}",
                decision.outcome(),
                decision.reason(),
                context.characterCount(),
                context.lineCount(),
                context.bracketedPaste(),
                decision.findingCodes());
        return decision;
    }

    private TerminalPastePolicyDecision decide(TerminalPastePolicyContext context) {
        List<String> findingCodes = context.inspectionResult()
                                           .findings()
                                           .stream()
                                           .map(finding -> finding.code())
                                           .distinct()
                                           .toList();
        if (context.hasFinding("paste.multiline") && context.policy() == TerminalPastePolicy.REJECT_MULTILINE) {
            return TerminalPastePolicyDecision.deny("paste.multiline.rejected", findingCodes);
        }
        if (context.inspectionResult()
                   .hasFindings() && context.policy() == TerminalPastePolicy.CONFIRM_MULTILINE) {
            return TerminalPastePolicyDecision.review("paste.findings.review", findingCodes);
        }
        return TerminalPastePolicyDecision.allow("paste.allowed", findingCodes);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public TerminalFeaturePolicyDecision decideClipboardRequest(TerminalSemanticEvent event, SessionPolicyContext context) {
        SessionPolicyContext policyContext = context == null ? SessionPolicyContext.unknown() : context;
        TerminalFeaturePolicyDecision decision = TerminalFeaturePolicyDecision.allow(
                "clipboard",
                "clipboard.remote-write.review");
        log.info(
                "Terminal feature policy decision feature={} outcome={} reason={} sessionId={} savedServerId={} connectionState={} shellState={} selection={} encodedBytes={}",
                decision.feature(),
                decision.outcome(),
                decision.reason(),
                policyContext.sessionId()
                             .orElse("unknown"),
                policyContext.savedServerId()
                             .orElse("unknown"),
                policyContext.connectionState()
                             .orElse("unknown"),
                policyContext.shellState(),
                event.attributes()
                     .getOrDefault("selection", ""),
                event.attributes()
                     .getOrDefault("encodedBytes", "0"));
        return decision;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public TerminalFeaturePolicyDecision decideHyperlink(TerminalSemanticEvent event, SessionPolicyContext context) {
        SessionPolicyContext policyContext = context == null ? SessionPolicyContext.unknown() : context;
        TerminalFeaturePolicyDecision decision = TerminalFeaturePolicyDecision.ignore(
                "hyperlink",
                "hyperlink.activation.deferred");
        log.info(
                "Terminal feature policy decision feature={} outcome={} reason={} sessionId={} savedServerId={} connectionState={} shellState={} active={}",
                decision.feature(),
                decision.outcome(),
                decision.reason(),
                policyContext.sessionId()
                             .orElse("unknown"),
                policyContext.savedServerId()
                             .orElse("unknown"),
                policyContext.connectionState()
                             .orElse("unknown"),
                policyContext.shellState(),
                event.attributes()
                     .getOrDefault("active", "false"));
        return decision;
    }

}
