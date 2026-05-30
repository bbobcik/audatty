package cz.auderis.audatty.terminal.core.paste;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Carries paste inspection finding data across terminal paste inspection boundaries.
 */

public record PasteInspectionFinding(
        String code,
        PasteInspectionSeverity severity,
        String explanation,
        Optional<PasteInspectionRange> range,
        Set<PasteInspectionAction> safeActions) {

    public PasteInspectionFinding {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Finding code must be specified");
        }
        if (severity == null) {
            throw new IllegalArgumentException("Finding severity must be specified");
        }
        if (explanation == null || explanation.isBlank()) {
            throw new IllegalArgumentException("Finding explanation must be specified");
        }
        range = range == null ? Optional.empty() : range;
        if (safeActions == null || safeActions.isEmpty()) {
            safeActions = EnumSet.of(PasteInspectionAction.CANCEL);
        } else {
            safeActions = Set.copyOf(safeActions);
        }
    }

    public static PasteInspectionFinding warning(
            String code,
            String explanation,
            Optional<PasteInspectionRange> range,
            Set<PasteInspectionAction> safeActions
    ) {
        return new PasteInspectionFinding(code, PasteInspectionSeverity.WARNING, explanation, range, safeActions);
    }

}
