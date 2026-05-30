package cz.auderis.audatty.terminal.swing;

/**
 * Carries terminal hyperlink activation data across Swing terminal boundaries.
 */

public record TerminalHyperlinkActivation(
        String uri,
        String id,
        int column,
        int row) {

    public TerminalHyperlinkActivation {
        uri = uri == null ? "" : uri;
        id = id == null ? "" : id;
        column = Math.max(-1, column);
        row = Math.max(-1, row);
    }

}
