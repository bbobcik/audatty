package cz.auderis.audatty.app.gui.shell;

import org.junit.jupiter.api.Test;

import java.awt.Rectangle;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class WindowsDisplayInventoryTest {
    @Test
    void keepsVerifiedIdentityAcrossRenumbering() {
        var left = mode("screen-1", -1920);
        var newPrimary = mode("screen-2", 0);
        var original = WindowsDisplayInventory.correlate(List.of(left), List.of(nativeScreen(-1920, "same-path"))).getFirst();
        var after = WindowsDisplayInventory.correlate(List.of(newPrimary), List.of(nativeScreen(0, "SAME-PATH"))).getFirst();
        assertThat(after.identity()).isPresent().isEqualTo(original.identity());
        assertThat(after.screenKey()).isNotEqualTo(original.screenKey());
    }

    @Test
    void distinguishesIdenticalMonitorModels() {
        var result = WindowsDisplayInventory.correlate(List.of(mode("left", -1920), mode("right", 0)),
                List.of(nativeScreen(-1920, "monitor-a"), nativeScreen(0, "monitor-b")));
        assertThat(result).extracting(DisplayObservation::label).containsOnly("Example Monitor");
        assertThat(result).extracting(DisplayObservation::identity).doesNotContain(Optional.empty()).doesNotHaveDuplicates();
    }

    @Test
    void leavesAmbiguousOrUnavailableIdentityEmpty() {
        var screens = List.of(mode("screen", 0));
        var clone = new WindowsDisplayInventory.NativeScreen(new Rectangle(0, 0, 1920, 1080),
                List.of(target("clone-a"), target("clone-b")));
        assertThat(WindowsDisplayInventory.correlate(screens, List.of(clone)).getFirst().identity()).isEmpty();
        assertThat(WindowsDisplayInventory.correlate(screens, List.of()).getFirst().identity()).isEmpty();
        assertThat(WindowsDisplayInventory.correlate(screens, List.of(nativeScreen(5, "wrong-origin")))
                .getFirst().identity()).isEmpty();
        assertThat(WindowsDisplayInventory.correlate(List.of(mode("a", 0), mode("b", -1920)),
                List.of(nativeScreen(0, "same-path"), nativeScreen(-1920, "SAME-PATH"))))
                .allSatisfy(screen -> assertThat(screen.identity()).isEmpty());
    }

    private static DisplayObservation mode(String key, int x) {
        return new DisplayObservation(key, new Rectangle(x, 0, 1280, 720), key, 1920, 1080, 1.5, 1.5,
                Optional.empty(), Optional.empty());
    }

    private static WindowsDisplayInventory.NativeScreen nativeScreen(int x, String path) {
        return new WindowsDisplayInventory.NativeScreen(new Rectangle(x, 0, 1920, 1080), List.of(target(path)));
    }

    private static WindowsDisplayInventory.Target target(String path) {
        return new WindowsDisplayInventory.Target(path, "Example Monitor");
    }
}
