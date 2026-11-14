package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.settings.WindowPlacement;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;

import java.awt.Dimension;
import java.awt.Rectangle;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class WindowPlacementSupportTest {
    private static Stream<Arguments> placements() {
        return Stream.of(
                Arguments.of("negative display", new WindowPlacement("secondary", 30, 45, 1000, 650, false),
                        new Rectangle(-1570, 45, 1000, 650)),
                Arguments.of("missing display", new WindowPlacement("missing", 30, 45, 920, 600, false),
                        new Rectangle(140, 100, 920, 600)),
                Arguments.of("oversized", new WindowPlacement("primary", -50, 90, 8200, 6500, false),
                        new Rectangle(0, 0, 1200, 800)),
                Arguments.of("small display", new WindowPlacement("small", 20, 30, 920, 560, false),
                        new Rectangle(1200, 0, 700, 490))
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("placements")
    void shouldRestoreInsideAUsableDisplay(String scenario, WindowPlacement saved, Rectangle expected) {
        var displays = List.of(
                new WindowPlacementSupport.Display("primary", new Rectangle(0, 0, 1200, 800)),
                new WindowPlacementSupport.Display("secondary", new Rectangle(-1600, 0, 1600, 900)),
                new WindowPlacementSupport.Display("small", new Rectangle(1200, 0, 700, 490)));
        assertThat(WindowPlacementSupport.restoreBounds(saved, displays, new Dimension(920, 560))).isEqualTo(expected);
    }
}
