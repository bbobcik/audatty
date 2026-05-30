package cz.auderis.audatty.terminal.swing;

/**
 * Defines the contract for terminal paste policy evaluator integrations in Swing terminal code.
 */

@FunctionalInterface
public interface TerminalPastePolicyEvaluator {

    TerminalPastePolicyDecision decidePaste(TerminalPastePolicyContext context);

}
