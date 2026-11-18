package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.Rectangle;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class DisplaySelectionTest {
    @ParameterizedTest
    @CsvSource({"-60,100,right,left", "-50,100,right,right", "-50,100,left,left", "120,10,left,none"})
    void selectsGreatestLogicalOverlap(int x, int width, String previous, String expected) {
        var displays = List.of(display("right", 0, 100, 1.5), display("left", -100, 100, 1));
        var winner = DisplaySelection.select(new Rectangle(x, 0, width, 80), displays, Optional.of(previous));
        assertThat(winner.map(DisplayObservation::screenKey).orElse("none")).isEqualTo(expected);
    }

    @Test
    void keepsTheGeometricWinnerEvenWithoutIdentityOrHalfTheArea() {
        var displays = List.of(display("left", -40, 40, 1), display("center", 0, 35, 1.5),
                display("right", 35, 25, 1));
        var winner = DisplaySelection.select(new Rectangle(-40, 0, 100, 80), displays, Optional.empty());
        assertThat(winner).contains(displays.getFirst());
        assertThat(winner.orElseThrow().identity()).isEmpty();
    }

    private static DisplayObservation display(String key, int x, int width, double scale) {
        return new DisplayObservation(key, new Rectangle(x, 0, width, 80), key,
                (int) (width * scale), (int) (80 * scale), scale, scale, Optional.empty(),
                key.equals("left") ? Optional.empty() : Optional.of(new DisplayId(key)));
    }
}
