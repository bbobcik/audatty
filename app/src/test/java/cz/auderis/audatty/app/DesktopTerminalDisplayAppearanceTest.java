package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.shell.DisplayObservation;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import cz.auderis.audatty.test.SwingTestSupport;
import org.junit.jupiter.api.Test;

import javax.swing.JPanel;
import java.awt.Point;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class DesktopTerminalDisplayAppearanceTest {
    @Test
    void rechecksOnHostChangeAndStopsClosedRegistration() {
        SwingTestSupport.runOnEdtAndWait(() -> {
            var observations = List.of(display("left", 0), display("right", 100));
            try (var appearance = new DesktopTerminalDisplayAppearance(() -> observations, (_, _) -> {})) {
                var pane = new Pane();
                var seen = new ArrayList<String>();
                var watch = appearance.watchDisplay(pane, result -> seen.add(result.map(DisplayObservation::screenKey).orElse("none")));
                appearance.acceptInventory(observations);
                appearance.refresh();
                assertThat(seen).containsExactly("none", "left");
                pane.position = new Point(150, 0);
                pane.showing = false;
                appearance.refresh();
                assertThat(seen).containsExactly("none", "left", "none");
                pane.showing = true;
                appearance.refresh();
                assertThat(seen).containsExactly("none", "left", "none", "right");
                watch.close();
                pane.position = new Point(0, 0);
                appearance.refresh();
                assertThat(seen).endsWith("right").hasSize(4);
            }
        });
    }

    @Test
    void reappliesOrdinaryAppearanceWhenThePaneReturnsWithoutAnIdentifiedDisplay() {
        SwingTestSupport.runOnEdtAndWait(() -> {
            var observations = List.of(display("left", 0));
            try (var appearance = new DesktopTerminalDisplayAppearance(() -> observations, (_, _) -> {})) {
                var pane = new Pane();
                var applied = new ArrayList<String>();
                appearance.watchDisplay(pane, result -> {
                    if (pane.isShowing()) applied.add(result.map(DisplayObservation::screenKey).orElse("ordinary"));
                });
                appearance.acceptInventory(observations);
                pane.showing = false;
                appearance.refresh();
                appearance.acceptInventory(List.of());
                pane.showing = true;
                appearance.refresh();
                assertThat(applied).containsExactly("ordinary", "left", "ordinary");
            }
        });
    }

    private static DisplayObservation display(String key, int x) {
        return new DisplayObservation(key, new Rectangle(x, 0, 100, 100), key, 100, 100, 1, 1,
                Optional.empty(), Optional.of(new DisplayId(key)));
    }

    @SuppressWarnings("serial")
    private static final class Pane extends JPanel {
        private Point position = new Point();
        private boolean showing = true;

        @Override public boolean isShowing() { return showing; }
        @Override public Point getLocationOnScreen() { return new Point(position); }
        @Override public Rectangle getVisibleRect() { return new Rectangle(0, 0, 30, 50); }
    }
}
