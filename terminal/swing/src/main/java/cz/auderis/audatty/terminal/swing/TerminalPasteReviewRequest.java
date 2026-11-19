package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionResult;

import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

/**
 * Carries terminal paste review request data across Swing terminal boundaries.
 */

public record TerminalPasteReviewRequest(String text, PasteInspectionResult inspectionResult, boolean enter, boolean allowEditorHandoff,
                                         Function<Draft, Candidate> evaluate) {

    public TerminalPasteReviewRequest(String text, PasteInspectionResult inspectionResult, boolean enter,
                                      Function<Draft, Candidate> evaluate) {
        this(text, inspectionResult, enter, true, evaluate);
    }

    public TerminalPasteReviewRequest {
        Objects.requireNonNull(text);
        Objects.requireNonNull(inspectionResult);
        Objects.requireNonNull(evaluate);
    }

    public record Draft(PasteInspectionAction action, String text) {
        public Draft {
            Objects.requireNonNull(action);
            Objects.requireNonNull(text);
        }

        @Override public String toString() {
            return action + " (" + text.length() + " characters)";
        }
    }

    public record Candidate(PasteInspectionResult inspection, TerminalPastePolicyDecision decision,
                            boolean bracketed, boolean hasText) {
        public boolean canSend() {
            return hasText && decision.outcome() != TerminalPastePolicyOutcome.DENY;
        }
    }

    @FunctionalInterface
    public interface Reviewer {
        Optional<Draft> review(TerminalPasteReviewRequest request);
    }

    @Override public String toString() {
        return "Paste review (" + text.length() + " characters)";
    }
}
