package cz.auderis.audatty.app;

/**
 * Defines the contract for terminal clipboard request handler integrations in desktop application code.
 */

@FunctionalInterface
interface TerminalClipboardRequestHandler {

    TerminalClipboardRequestHandler DENY = request -> false;

    boolean approve(TerminalClipboardRequest request);

}
