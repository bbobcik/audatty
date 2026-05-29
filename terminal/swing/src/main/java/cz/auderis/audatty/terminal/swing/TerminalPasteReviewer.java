package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;

import java.util.Optional;

@FunctionalInterface
public interface TerminalPasteReviewer {

    Optional<PasteInspectionAction> reviewPaste(TerminalPasteReviewRequest request);

}
