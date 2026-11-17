package cz.auderis.audatty.app.session;

import java.util.function.BooleanSupplier;

/**
 * Defines the contract for terminal clipboard request handler integrations in desktop application code.
 */

@FunctionalInterface
public interface TerminalClipboardRequestHandler {

    TerminalClipboardRequestHandler DENY = (request, isCurrent) -> false;

    boolean approve(TerminalClipboardRequest request, BooleanSupplier isCurrent);

}
