package cz.auderis.audatty.app.policy;

import cz.auderis.audatty.terminal.swing.TerminalPastePolicyContext;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicyDecision;

public interface TerminalFeaturePolicyService {

    TerminalPastePolicyDecision decidePaste(TerminalPastePolicyContext context);

}
