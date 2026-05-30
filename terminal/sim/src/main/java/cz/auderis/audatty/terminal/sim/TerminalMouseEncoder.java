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
        final int buttonCode = buttonCode(event);
        final int column = column(source, event, size);
        final int row = row(source, event, size);
        return sgrMouse(buttonCode, column, row, true);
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
        final int sourceWidth = Math.max(1, source.getWidth());
        final long scaledColumn = ((long) event.getX() * size.columns()) / sourceWidth + 1;
        return Math.clamp(scaledColumn, 1, size.columns());
    }

    private int row(Component source, MouseEvent event, TerminalSize size) {
        final int sourceHeight = Math.max(1, source.getHeight());
        final long scaledRow = ((long) event.getY() * size.rows()) / sourceHeight + 1;
        return Math.clamp(scaledRow, 1, size.rows());
    }

    /**
     * Handles the encode release operation.
     */
    public byte[] encodeRelease(Component source, MouseEvent event, TerminalSize size) {
        final int buttonCode = buttonCode(event);
        final int column = column(source, event, size);
        final int row = row(source, event, size);
        return sgrMouse(buttonCode, column, row, false);
    }

    /**
     * Handles the encode wheel operation.
     */
    public byte[] encodeWheel(Component source, MouseWheelEvent event, TerminalSize size) {
        int code = event.getWheelRotation() < 0 ? 64 : 65;
        final int column = column(source, event, size);
        final int row = row(source, event, size);
        return sgrMouse(code, column, row, true);
    }
}
