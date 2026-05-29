package cz.auderis.audatty.terminal.swing;

import java.util.List;

public record TerminalPastePolicyDecision(
        TerminalPastePolicyOutcome outcome,
        String reason,
        List<String> findingCodes) {

    public TerminalPastePolicyDecision {
        if (outcome == null) {
            throw new IllegalArgumentException("Paste policy outcome must be specified");
        }
        reason = reason == null || reason.isBlank() ? outcome.name().toLowerCase() : reason;
        findingCodes = findingCodes == null ? List.of() : List.copyOf(findingCodes);
    }

    public static TerminalPastePolicyDecision allow(String reason, List<String> findingCodes) {
        return new TerminalPastePolicyDecision(TerminalPastePolicyOutcome.ALLOW, reason, findingCodes);
    }

    public static TerminalPastePolicyDecision review(String reason, List<String> findingCodes) {
        return new TerminalPastePolicyDecision(TerminalPastePolicyOutcome.REVIEW, reason, findingCodes);
    }

    public static TerminalPastePolicyDecision deny(String reason, List<String> findingCodes) {
        return new TerminalPastePolicyDecision(TerminalPastePolicyOutcome.DENY, reason, findingCodes);
    }

}
