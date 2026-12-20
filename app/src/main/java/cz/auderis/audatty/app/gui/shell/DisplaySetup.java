package cz.auderis.audatty.app.gui.shell;

import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** The geometry of the desktop, independent of device enumeration and taskbar placement. */
public record DisplaySetup(List<Screen> screens) {
    public record Screen(int x, int y, int width, int height, int pixelWidth, int pixelHeight,
                         double scaleX, double scaleY, boolean primary) {
        public Screen {
            if (width <= 0 || height <= 0 || pixelWidth <= 0 || pixelHeight <= 0
                    || !Double.isFinite(scaleX) || !Double.isFinite(scaleY) || scaleX <= 0 || scaleY <= 0) {
                throw new IllegalArgumentException("Invalid display geometry");
            }
        }

        private boolean matches(DisplayObservation observed) {
            return observed.logicalBounds().equals(new Rectangle(x, y, width, height))
                    && observed.pixelWidth() == pixelWidth && observed.pixelHeight() == pixelHeight
                    && observed.scaleX() == scaleX && observed.scaleY() == scaleY;
        }
    }

    private static final Comparator<Screen> SCREEN_ORDER = Comparator.comparing(Screen::primary).reversed()
            .thenComparingInt(Screen::x).thenComparingInt(Screen::y)
            .thenComparingInt(Screen::width).thenComparingInt(Screen::height)
            .thenComparingInt(Screen::pixelWidth).thenComparingInt(Screen::pixelHeight)
            .thenComparingDouble(Screen::scaleX).thenComparingDouble(Screen::scaleY);

    public DisplaySetup {
        screens = screens.stream().sorted(SCREEN_ORDER).toList();
        if (screens.stream().filter(Screen::primary).count() != 1) throw new IllegalArgumentException("Missing primary display");
    }

    public boolean matchesInventory(List<DisplayObservation> observations) {
        if (observations.size() != screens.size()) return false;
        var unmatched = new ArrayList<>(observations);
        for (var screen : screens) {
            var observed = unmatched.stream().filter(screen::matches).findFirst();
            if (observed.isEmpty()) return false;
            unmatched.remove(observed.orElseThrow());
        }
        return true;
    }

    public static Optional<DisplaySetup> current() {
        var environment = GraphicsEnvironment.getLocalGraphicsEnvironment();
        try {
            var devices = environment.getScreenDevices();
            if (devices.length == 0) return Optional.empty();
            var primary = environment.getDefaultScreenDevice();
            var screens = java.util.Arrays.stream(devices).map(device -> {
                var configuration = device.getDefaultConfiguration();
                var bounds = configuration.getBounds();
                var scale = configuration.getDefaultTransform();
                var mode = device.getDisplayMode();
                return new Screen(bounds.x, bounds.y, bounds.width, bounds.height, mode.getWidth(), mode.getHeight(),
                        scale.getScaleX(), scale.getScaleY(), device == primary);
            }).toList();
            return Optional.of(new DisplaySetup(screens));
        } catch (java.awt.AWTError | IllegalArgumentException unavailable) {
            return Optional.empty();
        }
    }
}
