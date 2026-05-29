package cz.auderis.audatty.terminal.swing;

@FunctionalInterface
public interface TerminalHyperlinkActivationHandler {

    TerminalHyperlinkActivationHandler IGNORE = activation -> false;

    boolean activate(TerminalHyperlinkActivation activation);

}
