package cz.auderis.audatty.app.gui.shell;

import cz.auderis.audatty.settings.WindowPlacement;
import lombok.extern.slf4j.Slf4j;

import javax.swing.SwingUtilities;
import java.awt.Dimension;
import java.awt.Frame;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Restores and captures logical window placement on the EDT. */
@Slf4j
public final class WindowPlacementSupport {
    public record Display(String id, Rectangle workArea, String legacyId) {
        public Display(String id, Rectangle workArea) { this(id, workArea, id); }

        public Display {
            workArea = new Rectangle(workArea);
        }
    }

    private final Window window;
    private Rectangle normalBounds;
    private boolean captureQueued;

    public WindowPlacementSupport(Window window) {
        this.window = window;
        window.addComponentListener(new ComponentAdapter() {
            @Override public void componentShown(ComponentEvent event) { captureLater(); }
            @Override public void componentMoved(ComponentEvent event) { captureLater(); }
            @Override public void componentResized(ComponentEvent event) { captureLater(); }
        });
        if (window instanceof Frame frame) frame.addWindowStateListener(event -> captureLater());
    }

    public void restore(WindowPlacement placement, Dimension fallbackSize) {
        var displays = displays();
        var minimum = window.getMinimumSize();
        var preferred = displayFor(placement, displays);
        var work = preferred.workArea();
        window.setMinimumSize(new Dimension(Math.min(minimum.width, work.width), Math.min(minimum.height, work.height)));
        if (placement == null || !placement.hasUsableSize()) {
            if (placement != null) log.warn("Window placement ignored reason=INVALID_WINDOW_SIZE. Using the saved window size.");
            window.setSize(Math.min(fallbackSize.width, work.width), Math.min(fallbackSize.height, work.height));
            return;
        }
        if (window instanceof Frame frame) frame.setExtendedState(Frame.NORMAL);
        normalBounds = restoreBounds(placement, displays, minimum);
        window.setBounds(normalBounds);
        if (placement.maximized() && window instanceof Frame frame) frame.setExtendedState(Frame.MAXIMIZED_BOTH);
    }

    public Optional<WindowPlacement> snapshot() {
        captureNormalBounds();
        if (normalBounds == null) return Optional.empty();
        boolean maximized = window instanceof Frame frame && (frame.getExtendedState() & Frame.MAXIMIZED_BOTH) != 0;
        return Optional.of(placementOf(normalBounds, maximized));
    }

    public Optional<Rectangle> normalBounds() {
        captureNormalBounds();
        return Optional.ofNullable(normalBounds).map(Rectangle::new);
    }

    public static WindowPlacement placementOf(Rectangle bounds, boolean maximized) {
        return placementOf(bounds, maximized, displays());
    }

    public static WindowPlacement placementOf(Rectangle bounds, boolean maximized, List<Display> displays) {
        var display = displays.stream().max(Comparator.comparingLong(candidate -> overlap(candidate.workArea(), bounds)))
                .orElse(displays.getFirst());
        var work = display.workArea();
        return new WindowPlacement(display.id(), bounds.x - work.x, bounds.y - work.y,
                bounds.width, bounds.height, maximized);
    }

    public static Rectangle restoreBounds(WindowPlacement saved, List<Display> displays, Dimension minimum) {
        var display = displayFor(saved, displays);
        var work = display.workArea();
        int minWidth = Math.min(minimum.width, work.width);
        int minHeight = Math.min(minimum.height, work.height);
        int width = Math.clamp(saved.width(), minWidth, work.width);
        int height = Math.clamp(saved.height(), minHeight, work.height);
        boolean sameDisplay = matches(saved, display);
        int relativeX = sameDisplay ? Math.clamp(saved.x(), 0, work.width - width) : (work.width - width) / 2;
        int relativeY = sameDisplay ? Math.clamp(saved.y(), 0, work.height - height) : (work.height - height) / 2;
        return new Rectangle(work.x + relativeX, work.y + relativeY, width, height);
    }

    private static Display displayFor(WindowPlacement placement, List<Display> displays) {
        return placement == null ? displays.getFirst() : displays.stream()
                .filter(display -> matches(placement, display)).findFirst().orElse(displays.getFirst());
    }

    private static boolean matches(WindowPlacement placement, Display display) {
        return placement.displayId().equals(display.id()) || placement.displayId().equals(display.legacyId());
    }

    public static void recover(Window window) {
        var displays = displays();
        var bounds = window.getBounds();
        var best = displays.stream().max(Comparator.comparingLong(display -> overlap(display.workArea(), bounds)))
                .orElse(displays.getFirst());
        var area = best.workArea();
        if (area.contains(bounds)) return;
        var id = overlap(area, bounds) == 0 ? "" : best.id();
        var saved = new WindowPlacement(id, bounds.x - area.x, bounds.y - area.y, bounds.width, bounds.height, false);
        var minimum = window.getMinimumSize();
        window.setMinimumSize(new Dimension(Math.min(minimum.width, area.width), Math.min(minimum.height, area.height)));
        if (window instanceof Frame frame && frame.getExtendedState() != Frame.NORMAL) frame.setExtendedState(Frame.NORMAL);
        window.setBounds(restoreBounds(saved, displays, minimum));
    }

    private void captureLater() {
        if (captureQueued) return;
        captureQueued = true;
        SwingUtilities.invokeLater(() -> {
            captureQueued = false;
            captureNormalBounds();
        });
    }

    private void captureNormalBounds() {
        if (!window.isShowing()) return;
        if (window instanceof Frame frame && frame.getExtendedState() != Frame.NORMAL) return;
        var current = window.getBounds();
        if (current.width > 0 && current.height > 0) normalBounds = current;
    }

    private static long overlap(Rectangle area, Rectangle bounds) {
        var common = area.intersection(bounds);
        return (long) Math.max(0, common.width) * Math.max(0, common.height);
    }

    public static List<Display> displays() {
        var environment = GraphicsEnvironment.getLocalGraphicsEnvironment();
        var primary = environment.getDefaultScreenDevice();
        var result = new ArrayList<Display>();
        result.add(workArea(primary));
        for (var device : environment.getScreenDevices()) {
            if (device != primary) result.add(workArea(device));
        }
        return result;
    }

    private static Display workArea(GraphicsDevice device) {
        var config = device.getDefaultConfiguration();
        var bounds = config.getBounds();
        var insets = Toolkit.getDefaultToolkit().getScreenInsets(config);
        String id = bounds.x + ":" + bounds.y + ":" + bounds.width + ":" + bounds.height;
        return new Display(id, new Rectangle(bounds.x + insets.left, bounds.y + insets.top,
                Math.max(1, bounds.width - insets.left - insets.right), Math.max(1, bounds.height - insets.top - insets.bottom)),
                device.getIDstring());
    }
}
