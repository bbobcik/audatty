package cz.auderis.audatty.app.policy;

import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicyContext;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicyDecision;

/**
 * Defines the contract for terminal feature policy service integrations in terminal policy code.
 */

public interface TerminalFeaturePolicyService {

    TerminalPastePolicyDecision decidePaste(TerminalPastePolicyContext context);

    TerminalFeaturePolicyDecision decideClipboardRequest(TerminalSemanticEvent event, SessionPolicyContext context);

    TerminalFeaturePolicyDecision decideHyperlink(TerminalSemanticEvent event, SessionPolicyContext context);

}
