package cz.auderis.audatty.terminal.core.paste;

import java.util.List;

public record PasteInspectionResult(List<PasteInspectionFinding> findings) {

    public PasteInspectionResult {
        findings = findings == null ? List.of() : List.copyOf(findings);
    }

    public boolean hasFindings() {
        return !findings.isEmpty();
    }

}
