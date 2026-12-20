package cz.auderis.audatty.app.gui.shell;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class DisplaySetupMonitorTest {
    @ParameterizedTest
    @CsvSource({"-1920,1.0,true", "1920,1.0,false", "-1920,1.25,false"})
    void shouldOnlyUseInventoryForTheCurrentGeometry(int externalX, double externalScale, boolean matches) {
        var laptop = new DisplaySetup.Screen(0, 0, 1700, 1000, 2550, 1500, 1.5, 1.5, true);
        var external = new DisplaySetup.Screen(-1920, 0, 1920, 1080, 1920, 1080, 1, 1, false);
        var setup = new DisplaySetup(List.of(laptop, external));
        var inventory = List.of(
                new DisplayObservation("external", new Rectangle(externalX, 0, 1920, 1080), "External", 1920, 1080,
                        externalScale, externalScale, Optional.empty(), Optional.empty()),
                new DisplayObservation("laptop", new Rectangle(0, 0, 1700, 1000), "Laptop", 2550, 1500,
                        1.5, 1.5, Optional.empty(), Optional.empty()));

        assertThat(setup.matchesInventory(inventory)).isEqualTo(matches);
    }

    @Test
    void acceptsOnlyStableChangesAndIgnoresDeviceOrder() {
        var laptop = new DisplaySetup.Screen(0, 0, 1700, 1000, 2550, 1500, 1.5, 1.5, true);
        var external = new DisplaySetup.Screen(-1920, 0, 1920, 1080, 1920, 1080, 1, 1, false);
        var undocked = new DisplaySetup(List.of(laptop));
        var docked = new DisplaySetup(List.of(laptop, external));
        var changes = new ArrayList<DisplaySetup>();
        var recoveries = new ArrayList<DisplaySetup>();
        var monitor = new DisplaySetupMonitor(undocked, (previous, current) -> changes.add(current),
                () -> recoveries.add(undocked));

        assertThat(new DisplaySetup(List.of(external, laptop))).isEqualTo(docked);
        assertThat(monitor.observe(docked)).isFalse();
        assertThat(monitor.observe(null)).isFalse();
        assertThat(monitor.observe(undocked)).isFalse();
        assertThat(changes).isEmpty();
        assertThat(recoveries).containsExactly(undocked);
        assertThat(monitor.observe(docked)).isFalse();
        assertThat(monitor.observe(docked)).isFalse();
        assertThat(changes).containsExactly(docked);
        assertThat(monitor.observe(docked)).isTrue();
    }
}
