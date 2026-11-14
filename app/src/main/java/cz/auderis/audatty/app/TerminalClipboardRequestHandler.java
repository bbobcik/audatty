package cz.auderis.audatty.app;

import java.util.function.BooleanSupplier;

/**
 * Defines the contract for terminal clipboard request handler integrations in desktop application code.
 */

@FunctionalInterface
interface TerminalClipboardRequestHandler {

    TerminalClipboardRequestHandler DENY = (request, isCurrent) -> false;

    boolean approve(TerminalClipboardRequest request, BooleanSupplier isCurrent);

}
