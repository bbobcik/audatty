package cz.auderis.audatty.app.policy;

import cz.auderis.audatty.terminal.core.paste.PasteInspectionAction;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionFinding;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionRange;
import cz.auderis.audatty.terminal.core.paste.PasteInspectionResult;
import cz.auderis.audatty.terminal.core.TerminalSemanticEvent;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicy;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicyContext;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicyOutcome;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides default terminal feature policy service test behavior for terminal policy code.
 */

class DefaultTerminalFeaturePolicyServiceTest {

    /**
     * Coordinates the paste policy cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> pastePolicyCases() {
        return Stream.of(
                Arguments.of(
                        TerminalPastePolicy.REJECT_MULTILINE,
                        findings("paste.multiline"),
                        TerminalPastePolicyOutcome.DENY,
                        "paste.multiline.rejected"),
                Arguments.of(
                        TerminalPastePolicy.CONFIRM_MULTILINE,
                        findings("paste.trailing-newline"),
                        TerminalPastePolicyOutcome.REVIEW,
                        "paste.findings.review"),
                Arguments.of(
                        TerminalPastePolicy.PASTE_IMMEDIATELY,
                        findings("paste.trailing-newline"),
                        TerminalPastePolicyOutcome.ALLOW,
                        "paste.allowed"),
                Arguments.of(
                        TerminalPastePolicy.CONFIRM_MULTILINE,
                        new PasteInspectionResult(java.util.List.of()),
                        TerminalPastePolicyOutcome.ALLOW,
                        "paste.allowed"));
    }

    /**
     * Finds the findings entry in the current model.
     */
    private static PasteInspectionResult findings(String code) {
        return new PasteInspectionResult(java.util.List.of(PasteInspectionFinding.warning(
                code,
                "Finding " + code,
                Optional.of(new PasteInspectionRange(0, 1)),
                Set.of(PasteInspectionAction.CANCEL))));
    }

    @ParameterizedTest
    @MethodSource("pastePolicyCases")
    void shouldDecidePasteFromPolicyAndFindings(
            TerminalPastePolicy policy,
            PasteInspectionResult inspectionResult,
            TerminalPastePolicyOutcome expectedOutcome,
            String expectedReason
    ) {
        // Given
        DefaultTerminalFeaturePolicyService service = new DefaultTerminalFeaturePolicyService();
        TerminalPastePolicyContext context = new TerminalPastePolicyContext(policy, inspectionResult, 12, 2, true);

        // When
        var decision = service.decidePaste(context);

        // Then
        assertThat(decision.outcome()).isEqualTo(expectedOutcome);
        assertThat(decision.reason()).isEqualTo(expectedReason);
        assertThat(decision.findingCodes())
                .containsExactlyElementsOf(inspectionResult.findings()
                                                           .stream()
                                                           .map(PasteInspectionFinding::code)
                                                           .distinct()
                                                           .toList());
    }

    /**
     * Coordinates the should require review for remote clipboard requests by default helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRequireReviewForRemoteClipboardRequestsByDefault() {
        // Given
        DefaultTerminalFeaturePolicyService service = new DefaultTerminalFeaturePolicyService();

        // When
        TerminalFeaturePolicyDecision decision = service.decideClipboardRequest(
                TerminalSemanticEvent.clipboardRequest(12, "c", 8),
                SessionPolicyContext.unknown());

        // Then
        assertThat(decision.feature()).isEqualTo("clipboard");
        assertThat(decision.outcome()).isEqualTo(TerminalFeaturePolicyOutcome.ALLOW);
        assertThat(decision.reason()).isEqualTo("clipboard.remote-write.review");
    }

    /**
     * Coordinates the should ignore hyperlink activation by default helper behavior for the surrounding workflow.
     */
    @Test
    void shouldIgnoreHyperlinkActivationByDefault() {
        // Given
        DefaultTerminalFeaturePolicyService service = new DefaultTerminalFeaturePolicyService();

        // When
        TerminalFeaturePolicyDecision decision = service.decideHyperlink(
                TerminalSemanticEvent.hyperlink(20, "https://example.test", "", true),
                SessionPolicyContext.unknown());

        // Then
        assertThat(decision.feature()).isEqualTo("hyperlink");
        assertThat(decision.outcome()).isEqualTo(TerminalFeaturePolicyOutcome.IGNORE);
        assertThat(decision.reason()).isEqualTo("hyperlink.activation.deferred");
    }

}
