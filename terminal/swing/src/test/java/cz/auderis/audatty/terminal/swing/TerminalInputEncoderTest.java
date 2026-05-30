package cz.auderis.audatty.terminal.swing;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import javax.swing.JPanel;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides terminal input encoder test behavior for Swing terminal code.
 */

class TerminalInputEncoderTest {

    private final TerminalInputEncoder encoder = new TerminalInputEncoder();

    /**
     * Coordinates the pressed key cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> pressedKeyCases() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_ENTER, "\r"),
                Arguments.of(KeyEvent.VK_BACK_SPACE, "\u007F"),
                Arguments.of(KeyEvent.VK_UP, "\u001B[A"),
                Arguments.of(KeyEvent.VK_DELETE, "\u001B[3~"),
                Arguments.of(KeyEvent.VK_PAGE_DOWN, "\u001B[6~"),
                Arguments.of(KeyEvent.VK_F1, "\u001BOP"),
                Arguments.of(KeyEvent.VK_F12, "\u001B[24~"));
    }

    private static Stream<Arguments> typedKeyCases() {
        return Stream.of(
                Arguments.of('a', "a"),
                Arguments.of('ž', "ž"));
    }

    private static Stream<Arguments> applicationCursorCases() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_UP, "\u001BOA"),
                Arguments.of(KeyEvent.VK_DOWN, "\u001BOB"),
                Arguments.of(KeyEvent.VK_RIGHT, "\u001BOC"),
                Arguments.of(KeyEvent.VK_LEFT, "\u001BOD"));
    }

    /**
     * Coordinates the modified cursor cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> modifiedCursorCases() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_UP, KeyEvent.SHIFT_DOWN_MASK, "\u001B[1;2A"),
                Arguments.of(KeyEvent.VK_RIGHT, KeyEvent.ALT_DOWN_MASK, "\u001B[1;3C"),
                Arguments.of(KeyEvent.VK_LEFT, KeyEvent.CTRL_DOWN_MASK, "\u001B[1;5D"));
    }

    /**
     * Coordinates the modified function and editing cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> modifiedFunctionAndEditingCases() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_F1, KeyEvent.SHIFT_DOWN_MASK, "\u001B[1;2P"),
                Arguments.of(KeyEvent.VK_F4, KeyEvent.CTRL_DOWN_MASK, "\u001B[1;5S"),
                Arguments.of(KeyEvent.VK_F12, KeyEvent.ALT_DOWN_MASK, "\u001B[24;3~"),
                Arguments.of(KeyEvent.VK_DELETE, KeyEvent.CTRL_DOWN_MASK, "\u001B[3;5~"),
                Arguments.of(KeyEvent.VK_PAGE_DOWN, KeyEvent.SHIFT_DOWN_MASK, "\u001B[6;2~"));
    }

    /**
     * Coordinates the alt printable cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> altPrintableCases() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_1, "\u001B1"),
                Arguments.of(KeyEvent.VK_A, "\u001Ba"),
                Arguments.of(KeyEvent.VK_Z, "\u001Bz"));
    }

    /**
     * Coordinates the application keypad cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> applicationKeypadCases() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_NUMPAD0, "\u001BOp"),
                Arguments.of(KeyEvent.VK_NUMPAD5, "\u001BOu"),
                Arguments.of(KeyEvent.VK_DECIMAL, "\u001BOn"),
                Arguments.of(KeyEvent.VK_ADD, "\u001BOk"));
    }

    private static Stream<Arguments> pasteCases() {
        return Stream.of(
                Arguments.of("abc", false, "abc"),
                Arguments.of("abc", true, "\u001B[200~abc\u001B[201~"));
    }

    /**
     * Coordinates the control key cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> controlKeyCases() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_A, (byte) 0x01),
                Arguments.of(KeyEvent.VK_B, (byte) 0x02),
                Arguments.of(KeyEvent.VK_Z, (byte) 0x1A),
                Arguments.of(KeyEvent.VK_OPEN_BRACKET, (byte) 0x1B),
                Arguments.of(KeyEvent.VK_SPACE, (byte) 0x00));
    }

    /**
     * Coordinates the should encode pressed keys helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("pressedKeyCases")
    void shouldEncodePressedKeys(int keyCode, String expectedSequence) {
        // Given
        KeyEvent event = new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, 0, keyCode, KeyEvent.CHAR_UNDEFINED);

        // When / Then
        assertThat(encoder.encode(event))
                .hasValue(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the should encode typed keys helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("typedKeyCases")
    void shouldEncodeTypedKeys(char character, String expectedSequence) {
        // Given
        KeyEvent event = new KeyEvent(new JPanel(), KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, character);

        // When / Then
        assertThat(encoder.encode(event))
                .hasValue(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the should encode application cursor keys helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("applicationCursorCases")
    void shouldEncodeApplicationCursorKeys(int keyCode, String expectedSequence) {
        // Given
        KeyEvent event = new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, 0, keyCode, KeyEvent.CHAR_UNDEFINED);

        // When / Then
        assertThat(encoder.encode(event, true))
                .hasValue(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the should encode modified cursor keys helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("modifiedCursorCases")
    void shouldEncodeModifiedCursorKeys(int keyCode, int modifiersEx, String expectedSequence) {
        // Given
        KeyEvent event = new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, modifiersEx, keyCode, KeyEvent.CHAR_UNDEFINED);

        // When / Then
        assertThat(encoder.encode(event, false))
                .hasValue(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the should encode modified cursor keys when application cursor mode is active helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("modifiedCursorCases")
    void shouldEncodeModifiedCursorKeysWhenApplicationCursorModeIsActive(int keyCode, int modifiersEx, String expectedSequence) {
        // Given
        KeyEvent event = new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, modifiersEx, keyCode, KeyEvent.CHAR_UNDEFINED);

        // When / Then
        assertThat(encoder.encode(event, true))
                .hasValue(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the should encode modified function and editing keys helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("modifiedFunctionAndEditingCases")
    void shouldEncodeModifiedFunctionAndEditingKeys(int keyCode, int modifiersEx, String expectedSequence) {
        // Given
        KeyEvent event = new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, modifiersEx, keyCode, KeyEvent.CHAR_UNDEFINED);

        // When / Then
        assertThat(encoder.encode(event, false))
                .hasValue(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the should encode alt printable keys helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("altPrintableCases")
    void shouldEncodeAltPrintableKeys(int keyCode, String expectedSequence) {
        // Given
        KeyEvent event = new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, KeyEvent.ALT_DOWN_MASK, keyCode, KeyEvent.CHAR_UNDEFINED);

        // When / Then
        assertThat(encoder.encode(event, false))
                .hasValue(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the should encode application keypad keys helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("applicationKeypadCases")
    void shouldEncodeApplicationKeypadKeys(int keyCode, String expectedSequence) {
        // Given
        KeyEvent event = new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, 0, keyCode, KeyEvent.CHAR_UNDEFINED);

        // When / Then
        assertThat(encoder.encode(event, false, true))
                .hasValue(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Coordinates the should encode control keys helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("controlKeyCases")
    void shouldEncodeControlKeys(int keyCode, byte expectedByte) {
        // Given
        KeyEvent event = new KeyEvent(
                new JPanel(),
                KeyEvent.KEY_PRESSED,
                0,
                KeyEvent.CTRL_DOWN_MASK,
                keyCode,
                KeyEvent.CHAR_UNDEFINED);

        // When / Then
        assertThat(encoder.encode(event, false))
                .hasValue(new byte[] { expectedByte });
    }

    /**
     * Coordinates the application cursor cases helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("pasteCases")
    void shouldEncodePaste(String text, boolean bracketed, String expectedSequence) {
        assertThat(encoder.encodePaste(text, bracketed))
                .isEqualTo(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }
}
