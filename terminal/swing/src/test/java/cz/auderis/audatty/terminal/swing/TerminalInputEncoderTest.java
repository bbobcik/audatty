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
                Arguments.of(KeyEvent.VK_PAGE_DOWN, "\u001B[6~"));
    }

    private static Stream<Arguments> typedKeyCases() {
        return Stream.of(
                Arguments.of('a', "a"),
                Arguments.of('ž', "ž"));
    }
}
