package cz.auderis.audatty.app.semantic;

import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;

/**
 * Defines the contract for session semantic event sink integrations in semantic session code.
 */

public interface SessionSemanticEventSink {

    void acceptTerminalEvent(TerminalSemanticEvent event);

}
