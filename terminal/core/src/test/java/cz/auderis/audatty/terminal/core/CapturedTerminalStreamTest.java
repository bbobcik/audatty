package cz.auderis.audatty.terminal.core;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.params.provider.Arguments;

import static org.assertj.core.api.Assertions.assertThat;

class CapturedTerminalStreamTest {

    @ParameterizedTest(name = "{0}")
    @MethodSource("capturedStreams")
    void shouldReplayCapturedTerminalStream(String name, String stream, List<String> expectedLines) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(12, expectedLines.size()), 20);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept(stream.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(snapshot(screen)).isEqualTo(expectedLines);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("capturedStreams")
    void shouldReplayCapturedTerminalStreamFromOperations(String name, String stream, List<String> expectedLines) {
        // Given
        TerminalScreen parserScreen = new TerminalScreen(new TerminalSize(12, expectedLines.size()), 20);
        List<TerminalOperation> operations = new ArrayList<>();
        TerminalParser parser = new TerminalParser(
                parserScreen,
                TerminalParserOptions.defaults(),
                TerminalSemanticEventListener.IGNORE,
                operations::add);
        TerminalScreen replayScreen = new TerminalScreen(new TerminalSize(12, expectedLines.size()), 20);
        TerminalOperationApplier applier = new TerminalOperationApplier(replayScreen);

        // When
        parser.accept(stream.getBytes(StandardCharsets.UTF_8));
        operations.forEach(applier::onTerminalOperation);

        // Then
        assertThat(snapshot(replayScreen)).isEqualTo(expectedLines);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("capturedModeStreams")
    void shouldApplyCapturedTerminalModeStream(String name, String stream, CapturedModeState expectedState) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(12, 3), 20);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept(stream.getBytes(StandardCharsets.UTF_8));

        // Then
        assertModeState(screen, expectedState);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("capturedModeStreams")
    void shouldApplyCapturedTerminalModeStreamFromOperations(String name, String stream, CapturedModeState expectedState) {
        // Given
        TerminalScreen parserScreen = new TerminalScreen(new TerminalSize(12, 3), 20);
        List<TerminalOperation> operations = new ArrayList<>();
        TerminalParser parser = new TerminalParser(
                parserScreen,
                TerminalParserOptions.defaults(),
                TerminalSemanticEventListener.IGNORE,
                operations::add);
        TerminalScreen replayScreen = new TerminalScreen(new TerminalSize(12, 3), 20);
        TerminalOperationApplier applier = new TerminalOperationApplier(replayScreen);

        // When
        parser.accept(stream.getBytes(StandardCharsets.UTF_8));
        operations.forEach(applier::onTerminalOperation);

        // Then
        assertModeState(replayScreen, expectedState);
    }

    private static List<String> snapshot(TerminalScreen screen) {
        return IntStream.range(0, screen.size().rows())
                .mapToObj(screen::lineText)
                .toList();
    }

    private static void assertModeState(TerminalScreen screen, CapturedModeState expectedState) {
        assertThat(screen.bracketedPaste()).isEqualTo(expectedState.bracketedPaste());
        assertThat(screen.focusReporting()).isEqualTo(expectedState.focusReporting());
        assertThat(screen.synchronizedOutput()).isEqualTo(expectedState.synchronizedOutput());
        assertThat(screen.mouseTrackingMode()).isEqualTo(expectedState.mouseTrackingMode());
        assertThat(screen.sgrMouseMode()).isEqualTo(expectedState.sgrMouseMode());
        assertThat(screen.cursorShape()).isEqualTo(expectedState.cursorShape());
    }

    private static Stream<Arguments> capturedStreams() {
        return Stream.of(
                Arguments.of(
                        "alternate screen returns to shell buffer",
                        "shell\r\nprompt\u001B[?1049hfull-screen\u001B[2;1Hview\u001B[?1049l",
                        List.of("shell       ", "prompt      ", "            ")),
                Arguments.of(
                        "less style status repaint",
                        "line1\r\nline2\r\n:\u001B[3;1HPage 1\u001B[3;1HPage 2",
                        List.of("line1       ", "line2       ", "Page 2      ")),
                Arguments.of(
                        "truecolor tui header",
                        "\u001B[38;2;10;20;30mHEADER\u001B[0m\r\nbody",
                        List.of("HEADER      ", "body        ", "            ")),
                Arguments.of(
                        "vim style title and help repaint",
                        "\u001B]0;help.txt\u001B\\HELP\r\n\u001B[2;1H:help",
                        List.of("HELP        ", ":help       ", "            ")));
    }

    private static Stream<Arguments> capturedModeStreams() {
        return Stream.of(
                Arguments.of(
                        "tui enables focus bracketed paste and bar cursor",
                        "\u001B[?1004h\u001B[?2004h\u001B[6 q",
                        new CapturedModeState(
                                true,
                                true,
                                false,
                                TerminalMouseTrackingMode.NONE,
                                false,
                                TerminalCursorShape.BAR)),
                Arguments.of(
                        "tmux style synchronized output repaint ends cleanly",
                        "\u001B[?2026hstatus\r\u001B[?2026lready",
                        new CapturedModeState(
                                false,
                                false,
                                false,
                                TerminalMouseTrackingMode.NONE,
                                false,
                                TerminalCursorShape.DEFAULT)),
                Arguments.of(
                        "mouse reporting enables sgr any event mode",
                        "\u001B[?1003h\u001B[?1006h",
                        new CapturedModeState(
                                false,
                                false,
                                false,
                                TerminalMouseTrackingMode.ANY_EVENT,
                                true,
                                TerminalCursorShape.DEFAULT)));
    }

    private record CapturedModeState(
            boolean bracketedPaste,
            boolean focusReporting,
            boolean synchronizedOutput,
            TerminalMouseTrackingMode mouseTrackingMode,
            boolean sgrMouseMode,
            TerminalCursorShape cursorShape
    ) {
    }

}
