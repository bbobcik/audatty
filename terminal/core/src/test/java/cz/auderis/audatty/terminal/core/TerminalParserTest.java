package cz.auderis.audatty.terminal.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides terminal parser test behavior for terminal core code.
 */

class TerminalParserTest {

    @ParameterizedTest
    @MethodSource("notificationCases")
    void emitsOnlyCompleteTitleNotificationWithoutRetainingItsText(String metadata, String title, boolean expected) {
        var events = new java.util.ArrayList<TerminalSemanticEvent>();
        var parser = new TerminalParser(new TerminalScreen(new TerminalSize(12, 2), 10),
                TerminalParserOptions.defaults(), events::add);
        parser.accept(("\u001B]99;" + metadata + ";").getBytes(StandardCharsets.UTF_8));
        assertThat(events).isEmpty();
        parser.accept((title + "\u001B\\").getBytes(StandardCharsets.UTF_8));
        assertThat(events.stream().filter(event -> event.type().name().equals("NOTIFICATION_REQUEST")))
                .hasSize(expected ? 1 : 0)
                .allSatisfy(event -> assertThat(event.attributes()).isEmpty());
    }

    private static Stream<Arguments> notificationCases() {
        return Stream.of(
                Arguments.of("", "Deployment waiting", true),
                Arguments.of("i=build:p=title:d=1", "Done", true),
                Arguments.of("p=title:d=0", "Chunk", false),
                Arguments.of("p=?", "Probe", false),
                Arguments.of("a=report", "", false),
                Arguments.of("d=bad", "Bad", false),
                Arguments.of("", "x".repeat(5000), false));
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void shouldConsumeOversizedIntermediatesAndRecover(boolean csi) {
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        TerminalParser parser = new TerminalParser(screen);
        String control = csi ? "\u001B[" : "\u001B#";
        String finalByte = csi ? "m" : "8";

        parser.accept(("AB" + control + " ".repeat(TerminalParser.MAX_INTERMEDIATE_CHARACTERS))
                .getBytes(StandardCharsets.UTF_8));
        parser.accept((" ".repeat(4096) + finalByte + "C\u001B[1GZ").getBytes(StandardCharsets.UTF_8));

        assertThat(screen.lineText(0)).isEqualTo("ZBC     ");
    }

    @Test
    void shouldBoundCombiningTextWithoutConsumingTheNextCell() {
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        TerminalParser parser = new TerminalParser(screen);

        parser.accept(("a" + "\u0301".repeat(4096) + "b").getBytes(StandardCharsets.UTF_8));

        assertThat(screen.cellAt(0, 0).text()).isEqualTo("a" + "\u0301".repeat(TerminalCell.MAX_TEXT_CODE_UNITS - 1));
        assertThat(screen.cellAt(1, 0).text()).isEqualTo("b");
    }

    /**
     * Coordinates the printable text and control cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> printableTextAndControlCases() {
        return Stream.of(
                Arguments.of("plain text", "plain text"),
                Arguments.of("line\rfeed", "feed"),
                Arguments.of("line\nnext", "line"));
    }

    /**
     * Coordinates the cursor movement cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> cursorMovementCases() {
        return Stream.of(
                Arguments.of("\u001B[2D", 0, 0),
                Arguments.of("\u001B[2B", 2, 2),
                Arguments.of("\u001B[3G", 2, 0),
                Arguments.of("\u001B[2;3H", 2, 1));
    }

    /**
     * Coordinates the erase sequence cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> eraseSequenceCases() {
        return Stream.of(
                Arguments.of("\u001B[K", "AB"),
                Arguments.of("\u001B[2K", ""),
                Arguments.of("\u001B[J", "AB"));
    }

    private static Stream<Arguments> characterEditSequenceCases() {
        return Stream.of(
                Arguments.of("\u001B[2@", "ab  cdef"),
                Arguments.of("\u001B[2P", "abef    "));
    }

    /**
     * Coordinates the line editing cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> lineEditingCases() {
        return Stream.of(
                Arguments.of("\u001B[L", "aaaa", "    ", "bbbb"),
                Arguments.of("\u001B[M", "aaaa", "cccc", "    "),
                Arguments.of("\u001B[T", "    ", "aaaa", "bbbb"),
                Arguments.of("\u001B[S", "bbbb", "cccc", "    "));
    }

    /**
     * Coordinates the scroll region cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> scrollRegionCases() {
        return Stream.of(
                Arguments.of("\u001B[3;1H\n", "aaaa", "cccc", "    ", "dddd"),
                Arguments.of("\u001B[2;1H\u001BM", "aaaa", "    ", "bbbb", "dddd"),
                Arguments.of("\u001B[2;1H\u001B[L", "aaaa", "    ", "bbbb", "dddd"),
                Arguments.of("\u001B[2;1H\u001B[M", "aaaa", "cccc", "    ", "dddd"),
                Arguments.of("\u001B[S", "aaaa", "cccc", "    ", "dddd"),
                Arguments.of("\u001B[T", "aaaa", "    ", "bbbb", "dddd"));
    }

    private static Stream<Arguments> cursorSaveRestoreCases() {
        return Stream.of(
                Arguments.of("\u001B[2;2H\u001B7\u001B[3;5H\u001B8"),
                Arguments.of("\u001B[2;2H\u001B[s\u001B[3;5H\u001B[u"));
    }

    /**
     * Coordinates the mouse tracking mode cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> mouseTrackingModeCases() {
        return Stream.of(
                Arguments.of("\u001B[?1000h", TerminalMouseTrackingMode.NORMAL, false),
                Arguments.of("\u001B[?1002h", TerminalMouseTrackingMode.BUTTON_EVENT, false),
                Arguments.of("\u001B[?1003h\u001B[?1006h", TerminalMouseTrackingMode.ANY_EVENT, true),
                Arguments.of("\u001B[?1003h\u001B[?1003l", TerminalMouseTrackingMode.NONE, false));
    }

    private static Stream<Arguments> applicationKeypadCases() {
        return Stream.of(
                Arguments.of("\u001B=", true),
                Arguments.of("\u001B=\u001B>", false));
    }

    /**
     * Coordinates the should parse printable text and common controls helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("printableTextAndControlCases")
    void shouldParsePrintableTextAndCommonControls(String input, String expectedFirstLine) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(12, 3), 10);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept(input.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(0)).startsWith(expectedFirstLine);
    }

    /**
     * Coordinates the should preserve utf8 across chunks helper behavior for the surrounding workflow.
     */
    @Test
    void shouldPreserveUtf8AcrossChunks() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(4, 1), 10);
        TerminalParser parser = new TerminalParser(screen);
        byte[] bytes = "AžB".getBytes(StandardCharsets.UTF_8);

        // When
        parser.accept(new byte[] { bytes[0], bytes[1] });
        parser.accept(new byte[] { bytes[2], bytes[3] });

        // Then
        assertThat(screen.lineText(0)).isEqualTo("AžB ");
    }

    /**
     * Coordinates the should apply cursor movement sequences helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("cursorMovementCases")
    void shouldApplyCursorMovementSequences(String sequence, int expectedColumn, int expectedRow) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(5, 4), 10);
        TerminalParser parser = new TerminalParser(screen);
        parser.accept("AB".getBytes(StandardCharsets.UTF_8));

        // When
        parser.accept(sequence.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.cursor()).isEqualTo(new TerminalCursor(expectedColumn, expectedRow, true));
    }

    /**
     * Coordinates the should apply sgr attributes and indexed colors helper behavior for the surrounding workflow.
     */
    @Test
    void shouldApplySgrAttributesAndIndexedColors() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(3, 1), 10);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept("\u001B[1;4;38;5;196mX".getBytes(StandardCharsets.UTF_8));

        // Then
        TerminalTextStyle style = screen.cellAt(0, 0)
                                        .style();
        assertThat(style.bold()).isTrue();
        assertThat(style.underline()).isTrue();
        assertThat(style.foreground()).isEqualTo(TerminalColor.indexed(196));
    }

    /**
     * Coordinates the should apply modern sgr attributes helper behavior for the surrounding workflow.
     */
    @Test
    void shouldApplyModernSgrAttributes() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(3, 1), 10);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept("\u001B[3;9mX".getBytes(StandardCharsets.UTF_8));

        // Then
        TerminalTextStyle style = screen.cellAt(0, 0)
                                        .style();
        assertThat(style.italic()).isTrue();
        assertThat(style.strikethrough()).isTrue();
    }

    /**
     * Coordinates the should apply truecolor sgr attributes helper behavior for the surrounding workflow.
     */
    @Test
    void shouldApplyTruecolorSgrAttributes() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(3, 1), 10);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept("\u001B[38;2;12;34;56;48;2;78;90;123mX".getBytes(StandardCharsets.UTF_8));

        // Then
        TerminalTextStyle style = screen.cellAt(0, 0)
                                        .style();
        assertThat(style.foreground()).isEqualTo(TerminalColor.rgb(12, 34, 56));
        assertThat(style.background()).isEqualTo(TerminalColor.rgb(78, 90, 123));
    }

    /**
     * Coordinates the should apply erase sequences helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("eraseSequenceCases")
    void shouldApplyEraseSequences(String sequence, String expectedPrefix) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(4, 2), 10);
        TerminalParser parser = new TerminalParser(screen);
        parser.accept("ABCD".getBytes(StandardCharsets.UTF_8));
        parser.accept("\r".getBytes(StandardCharsets.UTF_8));
        parser.accept("AB".getBytes(StandardCharsets.UTF_8));

        // When
        parser.accept(sequence.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(0)).startsWith(expectedPrefix);
    }

    /**
     * Coordinates the should apply character edit sequences helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("characterEditSequenceCases")
    void shouldApplyCharacterEditSequences(String sequence, String expectedLine) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        TerminalParser parser = new TerminalParser(screen);
        parser.accept("abcdef".getBytes(StandardCharsets.UTF_8));
        parser.accept("\u001B[3G".getBytes(StandardCharsets.UTF_8));

        // When
        parser.accept(sequence.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(0)).isEqualTo(expectedLine);
    }

    /**
     * Coordinates the should recover from unknown csi and osc sequences helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRecoverFromUnknownCsiAndOscSequences() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(6, 1), 10);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept("A\u001B[?9999h\u001B]0;title\u0007B".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(0)).isEqualTo("AB    ");
    }

    /**
     * Coordinates the should track bracketed paste mode helper behavior for the surrounding workflow.
     */
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "'\u001B[?2004h', true",
            "'\u001B[?2004l', false"
    })
    void shouldTrackBracketedPasteMode(String input, boolean expectedEnabled) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(10, 2), 10);
        TerminalParser parser = new TerminalParser(screen);
        if (!expectedEnabled) {
            parser.accept("\u001B[?2004h".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }

        // When
        parser.accept(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));

        // Then
        assertThat(screen.bracketedPaste()).isEqualTo(expectedEnabled);
    }

    /**
     * Coordinates the should track focus reporting mode helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "'\u001B[?1004h', true",
            "'\u001B[?1004l', false"
    })
    void shouldTrackFocusReportingMode(String input, boolean expectedEnabled) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(10, 2), 10);
        TerminalParser parser = new TerminalParser(screen);
        if (!expectedEnabled) {
            parser.accept("\u001B[?1004h".getBytes(StandardCharsets.UTF_8));
        }

        // When
        parser.accept(input.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.focusReporting()).isEqualTo(expectedEnabled);
    }

    /**
     * Coordinates the should track synchronized output mode helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "'\u001B[?2026h', true",
            "'\u001B[?2026l', false"
    })
    void shouldTrackSynchronizedOutputMode(String input, boolean expectedEnabled) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(10, 2), 10);
        TerminalParser parser = new TerminalParser(screen);
        if (!expectedEnabled) {
            parser.accept("\u001B[?2026h".getBytes(StandardCharsets.UTF_8));
        }

        // When
        parser.accept(input.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.synchronizedOutput()).isEqualTo(expectedEnabled);
    }

    /**
     * Coordinates the should track cursor shape helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "'\u001B[ q', DEFAULT",
            "'\u001B[1 q', BLOCK",
            "'\u001B[3 q', UNDERLINE",
            "'\u001B[5 q', BAR"
    })
    void shouldTrackCursorShape(String input, TerminalCursorShape expectedShape) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(10, 2), 10);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept(input.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.cursorShape()).isEqualTo(expectedShape);
    }

    /**
     * Coordinates the should track mouse private modes helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("mouseTrackingModeCases")
    void shouldTrackMousePrivateModes(String sequence, TerminalMouseTrackingMode expectedMode, boolean expectedSgr) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(10, 2), 10);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept(sequence.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.mouseTrackingMode()).isEqualTo(expectedMode);
        assertThat(screen.sgrMouseMode()).isEqualTo(expectedSgr);
    }

    /**
     * Coordinates the should track application keypad mode helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("applicationKeypadCases")
    void shouldTrackApplicationKeypadMode(String sequence, boolean expectedEnabled) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(10, 2), 10);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept(sequence.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.applicationKeypad()).isEqualTo(expectedEnabled);
    }

    /**
     * Coordinates the should consume character set designations without rendering selectors helper behavior for the surrounding workflow.
     */
    @Test
    void shouldConsumeCharacterSetDesignationsWithoutRenderingSelectors() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(6, 1), 10);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept("A\u001B(0B\u001B(B".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(0)).isEqualTo("AB    ");
    }

    /**
     * Coordinates the should use alternate screen for full screen applications helper behavior for the surrounding workflow.
     */
    @Test
    void shouldUseAlternateScreenForFullScreenApplications() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 2), 10);
        TerminalParser parser = new TerminalParser(screen);
        parser.accept("shell".getBytes(StandardCharsets.UTF_8));

        // When
        parser.accept("\u001B[?1049hhtop\u001B[?1049l".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(0)).startsWith("shell");
    }

    /**
     * Coordinates the should apply line editing sequences helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("lineEditingCases")
    void shouldApplyLineEditingSequences(String sequence, String expectedLine0, String expectedLine1, String expectedLine2) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(4, 3), 10);
        TerminalParser parser = new TerminalParser(screen);
        parser.accept("aaaa\r\nbbbb\r\ncccc".getBytes(StandardCharsets.UTF_8));
        parser.accept("\u001B[2;1H".getBytes(StandardCharsets.UTF_8));

        // When
        parser.accept(sequence.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(0)).isEqualTo(expectedLine0);
        assertThat(screen.lineText(1)).isEqualTo(expectedLine1);
        assertThat(screen.lineText(2)).isEqualTo(expectedLine2);
    }

    /**
     * Coordinates the should save and restore cursor helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("cursorSaveRestoreCases")
    void shouldSaveAndRestoreCursor(String sequence) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(5, 3), 10);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept(sequence.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.cursor()).isEqualTo(new TerminalCursor(1, 1, true));
    }

    @ParameterizedTest
    @MethodSource("scrollRegionCases")
    void shouldLimitScrollingAndLineEditingToScrollRegion(
            String sequence,
            String expectedLine0,
            String expectedLine1,
            String expectedLine2,
            String expectedLine3
    ) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(4, 4), 10);
        TerminalParser parser = new TerminalParser(screen);
        parser.accept((
                "\u001B[1;1Haaaa"
                        + "\u001B[2;1Hbbbb"
                        + "\u001B[3;1Hcccc"
                        + "\u001B[4;1Hdddd"
                        + "\u001B[2;3r").getBytes(StandardCharsets.UTF_8));

        // When
        parser.accept(sequence.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(0)).isEqualTo(expectedLine0);
        assertThat(screen.lineText(1)).isEqualTo(expectedLine1);
        assertThat(screen.lineText(2)).isEqualTo(expectedLine2);
        assertThat(screen.lineText(3)).isEqualTo(expectedLine3);
    }

    /**
     * Coordinates the should apply reverse index at top of screen helper behavior for the surrounding workflow.
     */
    @Test
    void shouldApplyReverseIndexAtTopOfScreen() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(4, 3), 10);
        TerminalParser parser = new TerminalParser(screen);
        parser.accept("aaaa\r\nbbbb\r\ncccc\u001B[H".getBytes(StandardCharsets.UTF_8));

        // When
        parser.accept("\u001BMzz".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(0)).isEqualTo("zz  ");
        assertThat(screen.lineText(1)).isEqualTo("aaaa");
        assertThat(screen.lineText(2)).isEqualTo("bbbb");
    }
}
