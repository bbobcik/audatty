package cz.auderis.audatty.terminal.core.paste;

public interface TerminalPasteInspector {

    String id();

    PasteInspectionResult inspect(String text);

}
