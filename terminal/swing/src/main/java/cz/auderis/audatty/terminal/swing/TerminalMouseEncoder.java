package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalMouseTrackingMode;

import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/**
 * Encodes Swing mouse events as xterm-compatible SGR mouse reports.
 * <p>
 * The encoder consumes terminal-grid coordinates that have already been
 * calculated by {@link TerminalPanel}.
 * It respects the mouse tracking mode stored in the core screen model and only
 * emits reports for SGR mouse mode, which is the coordinate encoding currently
 * supported by this Swing layer.
 */
public final class TerminalMouseEncoder {

    public Optional<byte[]> encode(
            MouseEvent event,
            TerminalPoint point,
            TerminalMouseTrackingMode mode,
            boolean sgrMouseMode
    ) {
        if (mode == TerminalMouseTrackingMode.NONE || !sgrMouseMode) {
            return Optional.empty();
        }
        return switch (event.getID()) {
            case MouseEvent.MOUSE_PRESSED -> buttonPress(event, point);
            case MouseEvent.MOUSE_RELEASED -> buttonRelease(event, point);
            case MouseEvent.MOUSE_DRAGGED -> buttonMotion(event, point, mode);
            case MouseEvent.MOUSE_MOVED -> anyMotion(event, point, mode);
            case MouseEvent.MOUSE_WHEEL -> wheel((MouseWheelEvent) event, point);
            default -> Optional.empty();
        };
    }

    private Optional<byte[]> buttonPress(MouseEvent event, TerminalPoint point) {
        int button = buttonCode(event);
        return button < 0 ? Optional.empty() : sgr(button + modifierCode(event), point, true);
    }

    private Optional<byte[]> buttonRelease(MouseEvent event, TerminalPoint point) {
        int button = buttonCode(event);
        return button < 0 ? Optional.empty() : sgr(button + modifierCode(event), point, false);
    }

    /**
     * Encodes drag reports for button-event and any-event tracking modes.
     * Normal tracking intentionally reports presses and releases only.
     */
    private Optional<byte[]> buttonMotion(MouseEvent event, TerminalPoint point, TerminalMouseTrackingMode mode) {
        if (mode == TerminalMouseTrackingMode.NORMAL) {
            return Optional.empty();
        }
        int button = buttonCodeFromModifiers(event);
        return button < 0 ? Optional.empty() : sgr(32 + button + modifierCode(event), point, true);
    }

    /**
     * Encodes pointer motion without a pressed button when any-event tracking is
     * active.
     */
    private Optional<byte[]> anyMotion(MouseEvent event, TerminalPoint point, TerminalMouseTrackingMode mode) {
        if (mode != TerminalMouseTrackingMode.ANY_EVENT) {
            return Optional.empty();
        }
        return sgr(35 + modifierCode(event), point, true);
    }

    private Optional<byte[]> wheel(MouseWheelEvent event, TerminalPoint point) {
        int code = event.getWheelRotation() < 0 ? 64 : 65;
        return sgr(code + modifierCode(event), point, true);
    }

    /**
     * Coordinates the button code helper behavior for the surrounding workflow.
     */
    private int buttonCode(MouseEvent event) {
        return switch (event.getButton()) {
            case MouseEvent.BUTTON1 -> 0;
            case MouseEvent.BUTTON2 -> 1;
            case MouseEvent.BUTTON3 -> 2;
            default -> -1;
        };
    }

    private Optional<byte[]> sgr(int code, TerminalPoint point, boolean press) {
        String sequence = "\u001B[<" + code + ';' + (point.column() + 1) + ';' + (point.row() + 1) + (press ? 'M' : 'm');
        return Optional.of(sequence.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Converts Swing modifier state to xterm's mouse modifier bit offsets.
     */
    private int modifierCode(MouseEvent event) {
        int result = 0;
        if (event.isShiftDown()) {
            result += 4;
        }
        if (event.isAltDown()) {
            result += 8;
        }
        if (event.isControlDown()) {
            result += 16;
        }
        return result;
    }

    /**
     * Coordinates the button code from modifiers helper behavior for the surrounding workflow.
     */
    private int buttonCodeFromModifiers(MouseEvent event) {
        int modifiers = event.getModifiersEx();
        if ((modifiers & MouseEvent.BUTTON1_DOWN_MASK) != 0) {
            return 0;
        }
        if ((modifiers & MouseEvent.BUTTON2_DOWN_MASK) != 0) {
            return 1;
        }
        if ((modifiers & MouseEvent.BUTTON3_DOWN_MASK) != 0) {
            return 2;
        }
        return -1;
    }

}
