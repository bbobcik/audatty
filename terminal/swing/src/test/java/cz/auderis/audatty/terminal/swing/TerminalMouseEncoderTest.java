package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalMouseTrackingMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import javax.swing.JPanel;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.params.provider.Arguments;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides terminal mouse encoder test behavior for Swing terminal code.
 */

class TerminalMouseEncoderTest {

    /**
     * Coordinates the mouse encoding cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> mouseEncodingCases() {
        return Stream.of(
                Arguments.of(mouse(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1, InputEvent.BUTTON1_DOWN_MASK), TerminalMouseTrackingMode.NORMAL, "\u001B[<0;5;3M"),
                Arguments.of(mouse(MouseEvent.MOUSE_RELEASED, MouseEvent.BUTTON1, 0), TerminalMouseTrackingMode.NORMAL, "\u001B[<0;5;3m"),
                Arguments.of(mouse(MouseEvent.MOUSE_DRAGGED, MouseEvent.NOBUTTON, InputEvent.BUTTON1_DOWN_MASK), TerminalMouseTrackingMode.BUTTON_EVENT, "\u001B[<32;5;3M"),
                Arguments.of(mouse(MouseEvent.MOUSE_MOVED, MouseEvent.NOBUTTON, 0), TerminalMouseTrackingMode.ANY_EVENT, "\u001B[<35;5;3M"),
                Arguments.of(wheel(-1), TerminalMouseTrackingMode.NORMAL, "\u001B[<64;5;3M"),
                Arguments.of(wheel(1), TerminalMouseTrackingMode.NORMAL, "\u001B[<65;5;3M"));
    }

    private static MouseEvent mouse(int id, int button, int modifiersEx) {
        return new MouseEvent(new JPanel(), id, 1L, modifiersEx, 10, 10, 1, false, button);
    }

    /**
     * Coordinates the wheel helper behavior for the surrounding workflow.
     */
    private static MouseWheelEvent wheel(int rotation) {
        return new MouseWheelEvent(
                new JPanel(),
                MouseEvent.MOUSE_WHEEL,
                1L,
                0,
                10,
                10,
                1,
                false,
                MouseWheelEvent.WHEEL_UNIT_SCROLL,
                1,
                rotation);
    }

    /**
     * Coordinates the ignored mouse encoding cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> ignoredMouseEncodingCases() {
        return Stream.of(
                Arguments.of(mouse(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1, InputEvent.BUTTON1_DOWN_MASK), TerminalMouseTrackingMode.NONE, false),
                Arguments.of(mouse(MouseEvent.MOUSE_DRAGGED, MouseEvent.NOBUTTON, InputEvent.BUTTON1_DOWN_MASK), TerminalMouseTrackingMode.NORMAL, true),
                Arguments.of(mouse(MouseEvent.MOUSE_MOVED, MouseEvent.NOBUTTON, 0), TerminalMouseTrackingMode.BUTTON_EVENT, true));
    }

    /**
     * Coordinates the should encode sgr mouse events helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("mouseEncodingCases")
    void shouldEncodeSgrMouseEvents(MouseEvent event, TerminalMouseTrackingMode mode, String expectedSequence) {
        // Given
        TerminalMouseEncoder encoder = new TerminalMouseEncoder();

        // When
        Optional<byte[]> encoded = encoder.encode(event, new TerminalPoint(4, 2), mode, true);

        // Then
        assertThat(encoded)
                .hasValueSatisfying(bytes -> assertThat(new String(bytes, StandardCharsets.UTF_8)).isEqualTo(expectedSequence));
    }

    private static Stream<Arguments> normalMouseEncodingCases() {
        return Stream.of(
                Arguments.of(mouse(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1, InputEvent.BUTTON1_DOWN_MASK), TerminalMouseTrackingMode.NORMAL, new int[] { 32, 37, 35 }),
                Arguments.of(mouse(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON3, InputEvent.BUTTON3_DOWN_MASK), TerminalMouseTrackingMode.NORMAL, new int[] { 34, 37, 35 }),
                Arguments.of(mouse(MouseEvent.MOUSE_RELEASED, MouseEvent.BUTTON1, 0), TerminalMouseTrackingMode.NORMAL, new int[] { 35, 37, 35 }),
                Arguments.of(mouse(MouseEvent.MOUSE_DRAGGED, MouseEvent.NOBUTTON, InputEvent.BUTTON1_DOWN_MASK), TerminalMouseTrackingMode.BUTTON_EVENT, new int[] { 64, 37, 35 }),
                Arguments.of(wheel(-1), TerminalMouseTrackingMode.NORMAL, new int[] { 96, 37, 35 }),
                Arguments.of(wheel(1), TerminalMouseTrackingMode.NORMAL, new int[] { 97, 37, 35 }));
    }

    @ParameterizedTest
    @MethodSource("normalMouseEncodingCases")
    void shouldEncodeNormalMouseEventsWhenSgrModeIsOff(MouseEvent event, TerminalMouseTrackingMode mode, int[] expectedPayload) {
        // Given
        TerminalMouseEncoder encoder = new TerminalMouseEncoder();

        // When
        Optional<byte[]> encoded = encoder.encode(event, new TerminalPoint(4, 2), mode, false);

        // Then
        byte[] expected = { 0x1B, '[', 'M', (byte) expectedPayload[0], (byte) expectedPayload[1], (byte) expectedPayload[2] };
        assertThat(encoded).hasValueSatisfying(bytes -> assertThat(bytes).containsExactly(expected));
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            222, 0, true
            223, 0, false
            0, 223, false
            """)
    void shouldDropNormalMouseEventsBeyondEncodableRange(int column, int row, boolean expectedEncoded) {
        // Given
        TerminalMouseEncoder encoder = new TerminalMouseEncoder();
        MouseEvent event = mouse(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1, InputEvent.BUTTON1_DOWN_MASK);

        // When
        Optional<byte[]> encoded = encoder.encode(event, new TerminalPoint(column, row), TerminalMouseTrackingMode.NORMAL, false);

        // Then
        assertThat(encoded.isPresent()).isEqualTo(expectedEncoded);
    }

    /**
     * Coordinates the should ignore mouse events when mode does not report them helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("ignoredMouseEncodingCases")
    void shouldIgnoreMouseEventsWhenModeDoesNotReportThem(MouseEvent event, TerminalMouseTrackingMode mode, boolean sgrMouseMode) {
        // Given
        TerminalMouseEncoder encoder = new TerminalMouseEncoder();

        // When / Then
        assertThat(encoder.encode(event, new TerminalPoint(4, 2), mode, sgrMouseMode)).isEmpty();
    }

}
