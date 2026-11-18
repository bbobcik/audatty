package cz.auderis.audatty.app.gui.shell;

import java.awt.Rectangle;
import java.util.List;
import java.util.Optional;

/** Chooses the display from pane geometry independently of Windows identity availability. */
public final class DisplaySelection {
    private DisplaySelection() {}

    public static Optional<DisplayObservation> select(Rectangle visiblePane, List<DisplayObservation> displays,
                                                       Optional<String> previousScreenKey) {
        DisplayObservation winner = null;
        long largestArea = 0;
        for (var display : displays) {
            var intersection = visiblePane.intersection(display.logicalBounds());
            if (intersection.isEmpty()) continue;
            long area = (long) intersection.width * intersection.height;
            if (area > largestArea || area == largestArea && precedes(display, winner, previousScreenKey)) {
                winner = display;
                largestArea = area;
            }
        }
        return Optional.ofNullable(winner);
    }

    private static boolean precedes(DisplayObservation candidate, DisplayObservation current, Optional<String> previous) {
        if (previous.filter(candidate.screenKey()::equals).isPresent()) return true;
        if (previous.filter(current.screenKey()::equals).isPresent()) return false;
        return candidate.screenKey().compareTo(current.screenKey()) < 0;
    }
}
