package cz.auderis.audatty.terminal.sim;

import cz.auderis.audatty.terminal.core.TerminalSize;

import java.awt.Component;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.nio.charset.StandardCharsets;

/**
 * Provides terminal mouse encoder behavior for terminal simulation code.
 */

public final class TerminalMouseEncoder {

    /**
     * Handles the encode press operation.
     */
    public byte[] encodePress(Component source, MouseEvent event, TerminalSize size) {
        return sgrMouse(buttonCode(event), column(source, event, size), row(source, event, size), true);
    }

    private byte[] sgrMouse(int buttonCode, int column, int row, boolean pressed) {
        String suffix = pressed ? "M" : "m";
        return ("\u001B[<" + buttonCode + ';' + column + ';' + row + suffix).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Coordinates the button code helper behavior for the surrounding workflow.
     */
    private int buttonCode(MouseEvent event) {
        return switch (event.getButton()) {
            case MouseEvent.BUTTON2 -> 1;
            case MouseEvent.BUTTON3 -> 2;
            default -> 0;
        };
    }

    private int column(Component source, MouseEvent event, TerminalSize size) {
        return Math.clamp(((long) event.getX() * size.columns()) / Math.max(1, source.getWidth()) + 1, 1, size.columns());
    }

    private int row(Component source, MouseEvent event, TerminalSize size) {
        return Math.clamp(((long) event.getY() * size.rows()) / Math.max(1, source.getHeight()) + 1, 1, size.rows());
    }

    /**
     * Handles the encode release operation.
     */
    public byte[] encodeRelease(Component source, MouseEvent event, TerminalSize size) {
        return sgrMouse(buttonCode(event), column(source, event, size), row(source, event, size), false);
    }

    /**
     * Handles the encode wheel operation.
     */
    public byte[] encodeWheel(Component source, MouseWheelEvent event, TerminalSize size) {
        int code = event.getWheelRotation() < 0 ? 64 : 65;
        return sgrMouse(code, column(source, event, size), row(source, event, size), true);
    }
}
