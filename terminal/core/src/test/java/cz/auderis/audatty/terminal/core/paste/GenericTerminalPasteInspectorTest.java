package cz.auderis.audatty.terminal.core.paste;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class GenericTerminalPasteInspectorTest {

    @ParameterizedTest
    @MethodSource("pasteFindingPresenceCases")
    void shouldReportOnlyPlatformNeutralPasteFindings(String text, boolean expectedFindings) {
        // Given
        TerminalPasteInspector inspector = new GenericTerminalPasteInspector();

        // When
        PasteInspectionResult result = inspector.inspect(text);

        // Then
        assertThat(result.hasFindings()).isEqualTo(expectedFindings);
    }

    @org.junit.jupiter.api.Test
    void shouldSelectDefaultInspectorWhenPreferredInspectorIsUnknown() {
        // Given
        TerminalPasteInspectorRegistry registry = TerminalPasteInspectorRegistry.defaults();

        // When
        TerminalPasteInspector selected = registry.select("shell-specific-missing");

        // Then
        assertThat(selected.id()).isEqualTo(GenericTerminalPasteInspector.ID);
    }

    @ParameterizedTest
    @MethodSource("pasteFindingCodeCases")
    void shouldUseStableFindingCodes(String text, String expectedCode) {
        // Given
        TerminalPasteInspector inspector = new GenericTerminalPasteInspector();

        // When
        PasteInspectionResult result = inspector.inspect(text);

        // Then
        assertThat(result.findings())
                .extracting(PasteInspectionFinding::code)
                .contains(expectedCode);
    }

    private static Stream<Arguments> pasteFindingPresenceCases() {
        return Stream.of(
                Arguments.of("plain command", false),
                Arguments.of("echo one\necho two", true),
                Arguments.of("echo run\n", true),
                Arguments.of("echo \u0001 hidden", true),
                Arguments.of("echo \u202Etxt", true));
    }

    private static Stream<Arguments> pasteFindingCodeCases() {
        return Stream.of(
                Arguments.of("echo one\necho two", "paste.multiline"),
                Arguments.of("echo run\n", "paste.trailing-newline"),
                Arguments.of("echo \u0001 hidden", "paste.control-character"),
                Arguments.of("echo \u202Etxt", "paste.bidi-control"));
    }

}
