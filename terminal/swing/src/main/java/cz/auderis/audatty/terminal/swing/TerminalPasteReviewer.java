package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;

import java.util.Optional;

/**
 * Defines the contract for terminal paste reviewer integrations in Swing terminal code.
 */

@FunctionalInterface
public interface TerminalPasteReviewer {

    Optional<PasteInspectionAction> reviewPaste(TerminalPasteReviewRequest request);

}
