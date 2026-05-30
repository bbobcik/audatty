package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalSize;

/**
 * Defines the contract for terminal size listener integrations in Swing terminal code.
 */

@FunctionalInterface
public interface TerminalSizeListener {

    void onTerminalSizeChanged(TerminalSize size);
}
