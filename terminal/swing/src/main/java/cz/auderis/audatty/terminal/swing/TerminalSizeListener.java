package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalSize;

@FunctionalInterface
public interface TerminalSizeListener {

    void onTerminalSizeChanged(TerminalSize size);
}
