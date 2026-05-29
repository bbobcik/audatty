package cz.auderis.audatty.terminal.core;

public interface TerminalStreamParser {

    TerminalScreen screen();

    void accept(byte[] bytes);

}
