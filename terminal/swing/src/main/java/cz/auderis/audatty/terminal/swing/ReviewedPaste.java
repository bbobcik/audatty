package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;
import cz.auderis.audatty.terminal.core.paste.TerminalPasteInspector;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** The inspected and reviewed paste workflow, independent of terminal presentation. */
@Slf4j
final class ReviewedPaste {
    private static final java.util.Set<String> EDITOR_REVIEWED_FINDINGS = java.util.Set.of(
            "paste.multiline", "paste.trailing-newline");
    @FunctionalInterface
    interface Composer {
        boolean send(String text, boolean enter, Predicate<byte[]> writer);
    }

    private final Supplier<TerminalPasteInspector> inspector;
    private final Supplier<TerminalPastePolicy> policy;
    private final Supplier<TerminalPastePolicyEvaluator> evaluator;
    private final Supplier<TerminalPasteReviewRequest.Reviewer> reviewer;
    private final BooleanSupplier bracketed;
    private final Consumer<TerminalPasteActivity> activity;
    private final Composer composer;

    ReviewedPaste(Supplier<TerminalPasteInspector> inspector, Supplier<TerminalPastePolicy> policy,
                  Supplier<TerminalPastePolicyEvaluator> evaluator, Supplier<TerminalPasteReviewRequest.Reviewer> reviewer,
                  BooleanSupplier bracketed, Consumer<TerminalPasteActivity> activity, Composer composer) {
        this.inspector = inspector;
        this.policy = policy;
        this.evaluator = evaluator;
        this.reviewer = reviewer;
        this.bracketed = bracketed;
        this.activity = activity;
        this.composer = composer;
    }

    boolean submit(String text, boolean enter, boolean allowEditorHandoff, BooleanSupplier isCurrent, Predicate<String> allowedText,
                   Predicate<byte[]> writer) {
        if (text == null || text.isEmpty() || !isCurrent.getAsBoolean()) return false;
        var original = assess(text);
        if (!original.canSend()) {
            emitActivity(original.decision(), Optional.empty(), text, "", original.decision().findingCodes());
            return false;
        }
        var candidate = original;
        String textToPaste = text;
        PasteInspectionAction action = PasteInspectionAction.PASTE_AS_IS;
        if (original.decision().outcome() == TerminalPastePolicyOutcome.REVIEW
                && (allowEditorHandoff || !confirmedInEditor(original))) {
            var draft = reviewer.get().review(new TerminalPasteReviewRequest(text, original.inspection(), enter, allowEditorHandoff,
                    edited -> assess(applyAction(edited.text(), edited.action()))));
            if (!isCurrent.getAsBoolean()) return false;
            action = draft.map(TerminalPasteReviewRequest.Draft::action).orElse(PasteInspectionAction.CANCEL);
            textToPaste = draft.map(edited -> applyAction(edited.text(), edited.action())).orElse("");
            if (textToPaste.isEmpty()) {
                emitActivity(original.decision(), Optional.of(action), text, "", original.decision().findingCodes());
                return false;
            }
            candidate = assess(textToPaste);
            if (!candidate.canSend()) {
                emitActivity(candidate.decision(), Optional.of(action), text, "", candidate.decision().findingCodes());
                return false;
            }
        }
        if (!isCurrent.getAsBoolean() || !allowedText.test(textToPaste)) return false;
        var codes = java.util.stream.Stream.concat(original.decision().findingCodes().stream(),
                candidate.decision().findingCodes().stream()).distinct().toList();
        emitActivity(original.decision(), Optional.of(action), text, textToPaste, codes);
        log.info("Terminal paste requested characters={} lines={} bracketed={} findings={}",
                textToPaste.length(), lineCount(textToPaste), bracketed.getAsBoolean(), candidate.inspection().findings().size());
        return composer.send(textToPaste, enter, bytes -> isCurrent.getAsBoolean() && writer.test(bytes));
    }

    private static boolean confirmedInEditor(TerminalPasteReviewRequest.Candidate candidate) {
        var findings = candidate.inspection().findings();
        return candidate.decision().reason().equals("paste.findings.review") && !findings.isEmpty()
                && findings.stream().allMatch(finding -> EDITOR_REVIEWED_FINDINGS.contains(finding.code()))
                && EDITOR_REVIEWED_FINDINGS.containsAll(candidate.decision().findingCodes());
    }

    private TerminalPasteReviewRequest.Candidate assess(String text) {
        var inspection = inspector.get().inspect(text);
        boolean isBracketed = bracketed.getAsBoolean();
        var context = new TerminalPastePolicyContext(policy.get(), inspection, text.length(), lineCount(text), isBracketed);
        var decision = Optional.ofNullable(evaluator.get().decidePaste(context))
                .orElseGet(() -> defaultPolicyDecision(context));
        return new TerminalPasteReviewRequest.Candidate(inspection, decision, isBracketed, !text.isEmpty());
    }

    static TerminalPastePolicyDecision defaultPolicyDecision(TerminalPastePolicyContext context) {
        var codes = context.inspectionResult().findings().stream().map(finding -> finding.code()).distinct().toList();
        if (context.hasFinding("paste.multiline") && context.policy() == TerminalPastePolicy.REJECT_MULTILINE) {
            return TerminalPastePolicyDecision.deny("paste.multiline.rejected", codes);
        }
        if (context.inspectionResult().hasFindings() && context.policy() == TerminalPastePolicy.CONFIRM_MULTILINE) {
            return TerminalPastePolicyDecision.review("paste.findings.review", codes);
        }
        return TerminalPastePolicyDecision.allow("paste.allowed", codes);
    }

    private void emitActivity(TerminalPastePolicyDecision decision, Optional<PasteInspectionAction> action,
                              String original, String emitted, List<String> codes) {
        var result = new TerminalPasteActivity(decision.outcome(), action, decision.reason(), original.length(),
                emitted.length(), lineCount(original), lineCount(emitted), bracketed.getAsBoolean(), codes);
        log.debug("Terminal paste activity emitted outcome={} selectedAction={} originalCharacters={} emittedCharacters={} findingCount={}",
                result.outcome(), result.selectedAction().orElse(null), result.originalCharacterCount(),
                result.emittedCharacterCount(), codes.size());
        activity.accept(result);
    }

    static int lineCount(String text) {
        if (text.isEmpty()) return 0;
        int lines = 1;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\r') {
                lines++;
                if (i + 1 < text.length() && text.charAt(i + 1) == '\n') i++;
            } else if (c == '\n') lines++;
        }
        return lines;
    }

    private static String applyAction(String text, PasteInspectionAction action) {
        return switch (action) {
            case CANCEL, OPEN_IN_COMMAND_EDITOR -> "";
            case PASTE_AS_IS -> text;
            case PASTE_LINE_BY_LINE -> text.replace("\r\n", "\r").replace('\n', '\r');
            case STRIP_FINAL_NEWLINE -> text.endsWith("\r\n") ? text.substring(0, text.length() - 2)
                    : text.endsWith("\r") || text.endsWith("\n") ? text.substring(0, text.length() - 1) : text;
        };
    }
}
