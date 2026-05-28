package cz.auderis.audatty.terminal.swing;

@FunctionalInterface
public interface TerminalInputListener {

    void onInput(byte[] bytes);
}
