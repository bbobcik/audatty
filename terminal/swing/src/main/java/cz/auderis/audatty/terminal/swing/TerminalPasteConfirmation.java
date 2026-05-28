package cz.auderis.audatty.terminal.swing;

@FunctionalInterface
public interface TerminalPasteConfirmation {

    boolean confirmMultilinePaste(String text);
}
