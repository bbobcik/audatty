package cz.auderis.audatty.app;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class CommandEditorModelTest {

    @ParameterizedTest
    @MethodSource("exactCases")
    void shouldPrepareExactText(String input, String expected) {
        assertThat(CommandEditorModel.exact(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @MethodSource("enterCases")
    void shouldPrepareTextWithEnter(String input, String expected) {
        assertThat(CommandEditorModel.withEnter(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            command,     true
            ' ',         true
            '',          false
            """)
    void shouldReportWhetherTextCanBeSent(String input, boolean expected) {
        assertThat(CommandEditorModel.canSend(input)).isEqualTo(expected);
    }

    private static Stream<Arguments> exactCases() {
        return Stream.of(
                Arguments.of("command", "command"),
                Arguments.of("a\nb", "a\nb"),
                Arguments.of("", ""));
    }

    private static Stream<Arguments> enterCases() {
        return Stream.of(
                Arguments.of("command", "command\n"),
                Arguments.of("a\nb", "a\nb\n"),
                Arguments.of("a\n", "a\n"),
                Arguments.of("", ""));
    }

}
