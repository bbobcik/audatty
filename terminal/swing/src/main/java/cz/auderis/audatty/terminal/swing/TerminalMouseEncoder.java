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
        if (mode == TerminalMouseTrackingMode.NONE) {
            return Optional.empty();
        }
        final Optional<Report> report = switch (event.getID()) {
            case MouseEvent.MOUSE_PRESSED -> buttonPress(event);
            case MouseEvent.MOUSE_RELEASED -> buttonRelease(event);
            case MouseEvent.MOUSE_DRAGGED -> buttonMotion(event, mode);
            case MouseEvent.MOUSE_MOVED -> anyMotion(event, mode);
            case MouseEvent.MOUSE_WHEEL -> wheel((MouseWheelEvent) event);
            default -> Optional.empty();
        };
        return report.flatMap(value -> sgrMouseMode ? sgr(value.code(), point, value.press()) : normal(value, point));
    }

    /**
     * Encodes a report in the legacy X10/normal format {@code CSI M Cb Cx Cy}.
     * Releases report button 3 because the legacy format cannot name the
     * released button; coordinates beyond 223 cannot be encoded and are
     * dropped.
     */
    private Optional<byte[]> normal(Report report, TerminalPoint point) {
        final int column = point.column() + 1;
        final int row = point.row() + 1;
        if (column > 223 || row > 223) {
            return Optional.empty();
        }
        final int code = report.press() ? report.code() : 3 + (report.code() & ~0b11);
        return Optional.of(new byte[] { 0x1B, '[', 'M', (byte) (32 + code), (byte) (32 + column), (byte) (32 + row) });
    }

    /**
     * Button code and press/release flag shared by SGR and normal encodings.
     */
    private record Report(int code, boolean press) {
    }

    private Optional<Report> buttonPress(MouseEvent event) {
        int button = buttonCode(event);
        return button < 0 ? Optional.empty() : Optional.of(new Report(button + modifierCode(event), true));
    }

    private Optional<Report> buttonRelease(MouseEvent event) {
        int button = buttonCode(event);
        return button < 0 ? Optional.empty() : Optional.of(new Report(button + modifierCode(event), false));
    }

    /**
     * Encodes drag reports for button-event and any-event tracking modes.
     * Normal tracking intentionally reports presses and releases only.
     */
    private Optional<Report> buttonMotion(MouseEvent event, TerminalMouseTrackingMode mode) {
        if (mode == TerminalMouseTrackingMode.NORMAL) {
            return Optional.empty();
        }
        int button = buttonCodeFromModifiers(event);
        return button < 0 ? Optional.empty() : Optional.of(new Report(32 + button + modifierCode(event), true));
    }

    /**
     * Encodes pointer motion without a pressed button when any-event tracking is
     * active.
     */
    private Optional<Report> anyMotion(MouseEvent event, TerminalMouseTrackingMode mode) {
        if (mode != TerminalMouseTrackingMode.ANY_EVENT) {
            return Optional.empty();
        }
        return Optional.of(new Report(35 + modifierCode(event), true));
    }

    private Optional<Report> wheel(MouseWheelEvent event) {
        int code = event.getWheelRotation() < 0 ? 64 : 65;
        return Optional.of(new Report(code + modifierCode(event), true));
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
