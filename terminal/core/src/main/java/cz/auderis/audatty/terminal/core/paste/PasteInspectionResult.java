package cz.auderis.audatty.terminal.core.paste;

import java.util.List;

/**
 * Carries paste inspection result data across terminal paste inspection boundaries.
 */

public record PasteInspectionResult(List<PasteInspectionFinding> findings) {

    public PasteInspectionResult {
        findings = findings == null ? List.of() : List.copyOf(findings);
    }

    /**
     * Returns whether has findings is true for the current state.
     */
    public boolean hasFindings() {
        return !findings.isEmpty();
    }

}
