package cz.auderis.audatty.app;

import java.awt.event.KeyEvent;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;
import cz.auderis.audatty.settings.SystemPreferences;

/** Recognizes two unmodified taps using a monotonic clock supplied by the caller. */
final class DoubleTapGesture {
    private final IntSupplier interval;
    private int heldKey;
    private int location;
    private int lastKey;
    private long pressedAt;
    private long releasedAt;

    DoubleTapGesture() {
        this(() -> SystemPreferences.DEFAULT_GESTURE_INTERVAL_MILLIS);
    }

    DoubleTapGesture(IntSupplier interval) {
        this.interval = interval;
    }

    boolean observe(int key, int keyLocation, boolean pressed, boolean unmodified, long now) {
        long limit = TimeUnit.MILLISECONDS.toNanos(interval.getAsInt());
        if (!unmodified || (key != KeyEvent.VK_ESCAPE && key != KeyEvent.VK_SHIFT)) {
            reset();
            return false;
        }
        if (pressed) {
            if (heldKey == key && location == keyLocation) return false;
            if (heldKey != 0) {
                reset();
                return false;
            }
            if (lastKey != key || now - releasedAt > limit) lastKey = 0;
            heldKey = key;
            location = keyLocation;
            pressedAt = now;
            return false;
        }
        if (heldKey != key || location != keyLocation || now - pressedAt > limit) {
            reset();
            return false;
        }
        heldKey = 0;
        boolean matched = lastKey == key && now - releasedAt <= limit;
        lastKey = matched ? 0 : key;
        releasedAt = now;
        return matched;
    }

    void reset() {
        heldKey = 0;
        lastKey = 0;
    }
}
