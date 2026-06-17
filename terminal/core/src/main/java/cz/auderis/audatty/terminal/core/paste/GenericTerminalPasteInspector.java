package cz.auderis.audatty.terminal.core.paste;

import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

/**
 * Built-in paste inspector for hazards that are independent of the current SSH
 * host, shell, or Swing user-interface policy.
 * <p>
 * The inspector reports multiline input, trailing line breaks that may execute
 * the current command, non-printing controls other than line breaks and tabs,
 * and Unicode bidirectional text controls.
 * Findings include stable codes and suggested actions so the Swing layer can
 * apply local policy without re-parsing the pasted text.
 */

@Slf4j
public final class GenericTerminalPasteInspector implements TerminalPasteInspector {

    public static final String ID = "generic";

    /**
     * {@inheritDoc}
     */
    @Override
    public String id() {
        return ID;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public PasteInspectionResult inspect(String text) {
        if (text == null || text.isEmpty()) {
            return new PasteInspectionResult(List.of());
        }
        List<PasteInspectionFinding> findings = new ArrayList<>();
        if (isMultiline(text)) {
            findings.add(PasteInspectionFinding.warning(
                    "paste.multiline",
                    "Paste contains multiple lines",
                    Optional.empty(),
                    EnumSet.of(
                            PasteInspectionAction.CANCEL,
                            PasteInspectionAction.PASTE_AS_IS,
                            PasteInspectionAction.PASTE_LINE_BY_LINE,
                            PasteInspectionAction.OPEN_IN_COMMAND_EDITOR)));
        }
        if (endsWithLineBreak(text)) {
            findings.add(PasteInspectionFinding.warning(
                    "paste.trailing-newline",
                    "Paste ends with a line break that may execute the command immediately",
                    Optional.of(new PasteInspectionRange(text.length() - 1, text.length())),
                    EnumSet.of(
                            PasteInspectionAction.CANCEL,
                            PasteInspectionAction.PASTE_AS_IS,
                            PasteInspectionAction.STRIP_FINAL_NEWLINE,
                            PasteInspectionAction.OPEN_IN_COMMAND_EDITOR)));
        }
        addControlCharacterFindings(text, findings);
        addBidiControlFindings(text, findings);
        if (!findings.isEmpty()) {
            log.info("Terminal paste inspection produced findings characterCount={} findingCount={}", text.length(), findings.size());
        }
        return new PasteInspectionResult(findings);
    }

    private static boolean isMultiline(String text) {
        return text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0;
    }

    private static boolean endsWithLineBreak(String text) {
        return text.endsWith("\n") || text.endsWith("\r");
    }

    private static void addControlCharacterFindings(String text, List<PasteInspectionFinding> findings) {
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (character == '\n' || character == '\r' || character == '\t') {
                continue;
            }
            if (Character.isISOControl(character)) {
                findings.add(PasteInspectionFinding.warning(
                        "paste.control-character",
                        "Paste contains a non-printing control character",
                        Optional.of(new PasteInspectionRange(index, index + 1)),
                        EnumSet.of(PasteInspectionAction.CANCEL, PasteInspectionAction.OPEN_IN_COMMAND_EDITOR)));
            }
        }
    }

    /**
     * Adds one finding for each Unicode bidirectional control character.
     * <p>
     * These characters can make command text display in an order that differs
     * from its logical execution order, so each finding points at the exact
     * UTF-16 range for review or removal in a command editor.
     */
    private static void addBidiControlFindings(String text, List<PasteInspectionFinding> findings) {
        for (int index = 0; index < text.length(); ) {
            int codePoint = text.codePointAt(index);
            if (isBidiControl(codePoint)) {
                findings.add(PasteInspectionFinding.warning(
                        "paste.bidi-control",
                        "Paste contains a bidirectional text control character",
                        Optional.of(new PasteInspectionRange(index, index + Character.charCount(codePoint))),
                        EnumSet.of(PasteInspectionAction.CANCEL, PasteInspectionAction.OPEN_IN_COMMAND_EDITOR)));
            }
            index += Character.charCount(codePoint);
        }
    }

    /**
     * Identifies Unicode format controls that affect bidirectional ordering.
     */
    private static boolean isBidiControl(int codePoint) {
        return switch (codePoint) {
            case 0x061C,
                 0x200E,
                 0x200F,
                 0x202A,
                 0x202B,
                 0x202C,
                 0x202D,
                 0x202E,
                 0x2066,
                 0x2067,
                 0x2068,
                 0x2069 -> true;
            default -> false;
        };
    }

}
