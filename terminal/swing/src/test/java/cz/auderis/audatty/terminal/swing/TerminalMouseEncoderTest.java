package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalMouseTrackingMode;
import org.junit.jupiter.params.ParameterizedTest;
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
                Arguments.of(mouse(MouseEvent.MOUSE_PRESSED, MouseEvent.BUTTON1, InputEvent.BUTTON1_DOWN_MASK), TerminalMouseTrackingMode.NORMAL, false),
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
