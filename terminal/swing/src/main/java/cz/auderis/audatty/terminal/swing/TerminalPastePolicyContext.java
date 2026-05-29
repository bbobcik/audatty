package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.paste.PasteInspectionResult;

public record TerminalPastePolicyContext(
        TerminalPastePolicy policy,
        PasteInspectionResult inspectionResult,
        int characterCount,
        int lineCount,
        boolean bracketedPaste) {

    public TerminalPastePolicyContext {
        policy = policy == null ? TerminalPastePolicy.CONFIRM_MULTILINE : policy;
        if (inspectionResult == null) {
            throw new IllegalArgumentException("Paste inspection result must be specified");
        }
        characterCount = Math.max(0, characterCount);
        lineCount = Math.max(0, lineCount);
    }

    public boolean hasFinding(String code) {
        return inspectionResult.findings().stream()
                .anyMatch(finding -> code.equals(finding.code()));
    }

}
