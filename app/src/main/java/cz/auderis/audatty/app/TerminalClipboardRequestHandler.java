package cz.auderis.audatty.app;

@FunctionalInterface
interface TerminalClipboardRequestHandler {

    TerminalClipboardRequestHandler DENY = request -> false;

    boolean approve(TerminalClipboardRequest request);

}
