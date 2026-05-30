package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;

import java.util.List;
import java.util.Optional;

/**
 * Carries terminal paste activity data across Swing terminal boundaries.
 */

public record TerminalPasteActivity(
        TerminalPastePolicyOutcome outcome,
        Optional<PasteInspectionAction> selectedAction,
        String reason,
        int originalCharacterCount,
        int emittedCharacterCount,
        int originalLineCount,
        int emittedLineCount,
        boolean bracketedPaste,
        List<String> findingCodes) {

    public TerminalPasteActivity {
        if (outcome == null) {
            throw new IllegalArgumentException("Paste activity outcome must be specified");
        }
        selectedAction = selectedAction == null ? Optional.empty() : selectedAction;
        reason = reason == null ? "" : reason;
        originalCharacterCount = Math.max(0, originalCharacterCount);
        emittedCharacterCount = Math.max(0, emittedCharacterCount);
        originalLineCount = Math.max(0, originalLineCount);
        emittedLineCount = Math.max(0, emittedLineCount);
        findingCodes = findingCodes == null ? List.of() : List.copyOf(findingCodes);
    }

}
