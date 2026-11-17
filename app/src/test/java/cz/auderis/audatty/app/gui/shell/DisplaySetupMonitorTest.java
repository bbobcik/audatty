package cz.auderis.audatty.app.gui.shell;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DisplaySetupMonitorTest {
    @Test
    void acceptsOnlyStableChangesAndIgnoresDeviceOrder() {
        var laptop = new DisplaySetup.Screen(0, 0, 1700, 1000, 2550, 1500, 1.5, 1.5, true);
        var external = new DisplaySetup.Screen(-1920, 0, 1920, 1080, 1920, 1080, 1, 1, false);
        var undocked = new DisplaySetup(List.of(laptop));
        var docked = new DisplaySetup(List.of(laptop, external));
        var changes = new ArrayList<DisplaySetup>();
        var monitor = new DisplaySetupMonitor(undocked, (previous, current) -> changes.add(current));

        assertThat(new DisplaySetup(List.of(external, laptop))).isEqualTo(docked);
        assertThat(monitor.observe(docked)).isFalse();
        assertThat(monitor.observe(null)).isFalse();
        assertThat(monitor.observe(undocked)).isTrue();
        assertThat(changes).isEmpty();
        assertThat(monitor.observe(docked)).isFalse();
        assertThat(monitor.observe(docked)).isFalse();
        assertThat(changes).containsExactly(docked);
        assertThat(monitor.observe(docked)).isTrue();
    }
}
