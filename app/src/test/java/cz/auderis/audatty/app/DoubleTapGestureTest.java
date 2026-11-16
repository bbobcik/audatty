package cz.auderis.audatty.app;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.event.KeyEvent;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DoubleTapGestureTest {
    @Test
    void overlappingShiftKeysAndAModifiedEscapeDoNotCountAsTaps() {
        var gesture = new DoubleTapGesture();
        assertThat(gesture.observe(KeyEvent.VK_SHIFT, KeyEvent.KEY_LOCATION_LEFT, true, true, 0)).isFalse();
        assertThat(gesture.observe(KeyEvent.VK_SHIFT, KeyEvent.KEY_LOCATION_RIGHT, true, true, 1)).isFalse();
        assertThat(gesture.observe(KeyEvent.VK_SHIFT, KeyEvent.KEY_LOCATION_LEFT, false, true, 2)).isFalse();
        assertThat(gesture.observe(KeyEvent.VK_SHIFT, KeyEvent.KEY_LOCATION_RIGHT, false, true, 3)).isFalse();
        event(gesture, KeyEvent.VK_SHIFT, true, 10);
        assertThat(event(gesture, KeyEvent.VK_SHIFT, false, 20)).isFalse();

        gesture.reset();
        event(gesture, KeyEvent.VK_ESCAPE, true, 0);
        event(gesture, KeyEvent.VK_ESCAPE, false, 10);
        assertThat(gesture.observe(KeyEvent.VK_ESCAPE, KeyEvent.KEY_LOCATION_STANDARD, true, false, 11)).isFalse();
        assertThat(event(gesture, KeyEvent.VK_ESCAPE, false, 20)).isFalse();
    }
    @ParameterizedTest
    @CsvSource({"250,250,true", "250,251,false", "750,500,true"})
    void measuresTheConfiguredIntervalBetweenCompleteTaps(int limit, int interval, boolean matches) {
        var gesture = new DoubleTapGesture(() -> limit);
        assertThat(event(gesture, KeyEvent.VK_SHIFT, true, 0)).isFalse();
        assertThat(event(gesture, KeyEvent.VK_SHIFT, true, 5)).isFalse();
        assertThat(event(gesture, KeyEvent.VK_SHIFT, false, 10)).isFalse();
        assertThat(event(gesture, KeyEvent.VK_SHIFT, true, interval)).isFalse();
        assertThat(event(gesture, KeyEvent.VK_SHIFT, false, 10 + interval)).isEqualTo(matches);
    }

    @ParameterizedTest
    @CsvSource({"true,false", "false,true", "true,true"})
    void cancelsOnContextResetOrInterveningKey(boolean reset, boolean otherKey) {
        var gesture = new DoubleTapGesture();
        event(gesture, KeyEvent.VK_ESCAPE, true, 0);
        event(gesture, KeyEvent.VK_ESCAPE, false, 10);
        if (reset) gesture.reset();
        if (otherKey) event(gesture, KeyEvent.VK_A, true, 15);
        event(gesture, KeyEvent.VK_ESCAPE, true, 20);
        assertThat(event(gesture, KeyEvent.VK_ESCAPE, false, 30)).isFalse();
    }

    private static boolean event(DoubleTapGesture gesture, int key, boolean pressed, int time) {
        return gesture.observe(key, KeyEvent.KEY_LOCATION_STANDARD, pressed, true, TimeUnit.MILLISECONDS.toNanos(time));
    }
}
