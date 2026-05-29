package cz.auderis.audatty.terminal.swing;

@FunctionalInterface
public interface TerminalPastePolicyEvaluator {

    TerminalPastePolicyDecision decidePaste(TerminalPastePolicyContext context);

}
