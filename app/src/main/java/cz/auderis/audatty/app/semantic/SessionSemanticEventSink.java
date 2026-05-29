package cz.auderis.audatty.app.semantic;

import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;

public interface SessionSemanticEventSink {

    void acceptTerminalEvent(TerminalSemanticEvent event);

}
