package cz.auderis.audatty.terminal.swing;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import javax.swing.JPanel;
import java.awt.event.KeyEvent;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class TerminalInputEncoderTest {

    private final TerminalInputEncoder encoder = new TerminalInputEncoder();

    @ParameterizedTest
    @MethodSource("pressedKeyCases")
    void shouldEncodePressedKeys(int keyCode, String expectedSequence) {
        // Given
        KeyEvent event = new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, 0, keyCode, KeyEvent.CHAR_UNDEFINED);

        // When / Then
        assertThat(encoder.encode(event))
                .hasValue(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @MethodSource("typedKeyCases")
    void shouldEncodeTypedKeys(char character, String expectedSequence) {
        // Given
        KeyEvent event = new KeyEvent(new JPanel(), KeyEvent.KEY_TYPED, 0, 0, KeyEvent.VK_UNDEFINED, character);

        // When / Then
        assertThat(encoder.encode(event))
                .hasValue(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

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

    @ParameterizedTest
    @MethodSource("applicationCursorCases")
    void shouldEncodeApplicationCursorKeys(int keyCode, String expectedSequence) {
        // Given
        KeyEvent event = new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, 0, keyCode, KeyEvent.CHAR_UNDEFINED);

        // When / Then
        assertThat(encoder.encode(event, true))
                .hasValue(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @MethodSource("modifiedCursorCases")
    void shouldEncodeModifiedCursorKeys(int keyCode, int modifiersEx, String expectedSequence) {
        // Given
        KeyEvent event = new KeyEvent(new JPanel(), KeyEvent.KEY_PRESSED, 0, modifiersEx, keyCode, KeyEvent.CHAR_UNDEFINED);

        // When / Then
        assertThat(encoder.encode(event, false))
                .hasValue(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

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

    @ParameterizedTest
    @MethodSource("pasteCases")
    void shouldEncodePaste(String text, boolean bracketed, String expectedSequence) {
        assertThat(encoder.encodePaste(text, bracketed))
                .isEqualTo(expectedSequence.getBytes(StandardCharsets.UTF_8));
    }

    private static Stream<Arguments> applicationCursorCases() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_UP, "\u001BOA"),
                Arguments.of(KeyEvent.VK_DOWN, "\u001BOB"),
                Arguments.of(KeyEvent.VK_RIGHT, "\u001BOC"),
                Arguments.of(KeyEvent.VK_LEFT, "\u001BOD"));
    }

    private static Stream<Arguments> modifiedCursorCases() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_UP, KeyEvent.SHIFT_DOWN_MASK, "\u001B[1;2A"),
                Arguments.of(KeyEvent.VK_RIGHT, KeyEvent.ALT_DOWN_MASK, "\u001B[1;3C"),
                Arguments.of(KeyEvent.VK_LEFT, KeyEvent.CTRL_DOWN_MASK, "\u001B[1;5D"));
    }

    private static Stream<Arguments> pasteCases() {
        return Stream.of(
                Arguments.of("abc", false, "abc"),
                Arguments.of("abc", true, "\u001B[200~abc\u001B[201~"));
    }

    private static Stream<Arguments> controlKeyCases() {
        return Stream.of(
                Arguments.of(KeyEvent.VK_A, (byte) 0x01),
                Arguments.of(KeyEvent.VK_B, (byte) 0x02),
                Arguments.of(KeyEvent.VK_Z, (byte) 0x1A),
                Arguments.of(KeyEvent.VK_OPEN_BRACKET, (byte) 0x1B),
                Arguments.of(KeyEvent.VK_SPACE, (byte) 0x00));
    }
}
