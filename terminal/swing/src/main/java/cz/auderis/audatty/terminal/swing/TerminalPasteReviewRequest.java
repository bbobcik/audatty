package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.paste.PasteInspectionResult;

/**
 * Carries terminal paste review request data across Swing terminal boundaries.
 */

public record TerminalPasteReviewRequest(String text, PasteInspectionResult inspectionResult) {

    public TerminalPasteReviewRequest {
        if (text == null) {
            text = "";
        }
        if (inspectionResult == null) {
            throw new IllegalArgumentException("Paste inspection result must be specified");
        }
    }

}
