package cz.auderis.audatty.terminal.core.paste;

/**
 * Defines the contract for terminal paste inspector integrations in terminal paste inspection code.
 */

public interface TerminalPasteInspector {

    String id();

    PasteInspectionResult inspect(String text);

}
