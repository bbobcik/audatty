package cz.auderis.audatty.terminal.core;

import java.util.Arrays;

/** Mutable tab-stop configuration, including the defaults applied on resize. */
final class TerminalTabStops {
    private boolean[] stops;

    TerminalTabStops(int columns) { reset(columns); }

    void reset(int columns) {
        stops = new boolean[columns];
        for (int column = 8; column < columns; column += 8) stops[column] = true;
    }

    void resize(int columns) {
        boolean[] old = stops;
        reset(columns);
        System.arraycopy(old, 0, stops, 0, Math.min(old.length, stops.length));
    }

    void set(int column) { stops[column] = true; }

    void clear(int column, int mode) {
        if (mode == 0) stops[column] = false;
        else if (mode == 3) Arrays.fill(stops, false);
    }

    int previous(int column, int count) {
        for (int index = 0; index < Math.max(1, count) && column > 0; index++) {
            column--;
            while (column > 0 && !stops[column]) column--;
        }
        return column;
    }

    int next(int column) {
        for (int candidate = column + 1; candidate < stops.length; candidate++) {
            if (stops[candidate]) return candidate;
        }
        return stops.length - 1;
    }
}
