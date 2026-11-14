package cz.auderis.audatty.terminal.swing;

import java.util.Objects;
import java.util.function.BooleanSupplier;
/**
 * Carries terminal hyperlink activation data across Swing terminal boundaries.
 */

public record TerminalHyperlinkActivation(
        String uri,
        String id,
        int column,
        int row,
        BooleanSupplier stillVisible) {

    public TerminalHyperlinkActivation(String uri, String id, int column, int row) {
        this(uri, id, column, row, () -> true);
    }

    public TerminalHyperlinkActivation {
        uri = uri == null ? "" : uri;
        id = id == null ? "" : id;
        column = Math.max(-1, column);
        row = Math.max(-1, row);
        stillVisible = Objects.requireNonNull(stillVisible);
    }

}
