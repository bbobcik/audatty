package cz.auderis.audatty.terminal.swing;

/**
 * Defines the contract for terminal hyperlink activation handler integrations in Swing terminal code.
 */

@FunctionalInterface
public interface TerminalHyperlinkActivationHandler {

    TerminalHyperlinkActivationHandler IGNORE = activation -> false;

    boolean activate(TerminalHyperlinkActivation activation);

}
