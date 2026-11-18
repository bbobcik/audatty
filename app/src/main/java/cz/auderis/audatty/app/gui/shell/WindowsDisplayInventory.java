package cz.auderis.audatty.app.gui.shell;

import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.WString;
import com.sun.jna.win32.StdCallLibrary;
import cz.auderis.audatty.settings.DisplayAppearanceProfile.DisplayId;
import lombok.extern.slf4j.Slf4j;

import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

/** Matches the current AWT screens to Windows monitor interfaces without persisting layout coordinates. */
@Slf4j
public final class WindowsDisplayInventory {
    public static final String IDENTITY_UNAVAILABLE = "Display identity is unavailable. Reconnect the display or use ordinary Appearance settings.";
    private final Supplier<List<NativeScreen>> nativeScreens;
    private boolean degraded;

    public WindowsDisplayInventory() {
        this(WindowsDisplayInventory::readNativeScreens);
    }

    WindowsDisplayInventory(Supplier<List<NativeScreen>> nativeScreens) {
        this.nativeScreens = nativeScreens;
    }

    public List<DisplayObservation> sample() {
        if (!Platform.isWindows() || GraphicsEnvironment.isHeadless()) return List.of();
        List<DisplayObservation> screens = awtScreens();
        List<NativeScreen> nativeSnapshot;
        try {
            nativeSnapshot = nativeScreens.get();
        } catch (RuntimeException | LinkageError failure) {
            nativeSnapshot = List.of();
        }
        var observed = correlate(screens, nativeSnapshot);
        boolean unavailable = observed.stream().anyMatch(display -> display.identity().isEmpty());
        if (unavailable && !degraded) log.warn("Read display identity reason=DISPLAY_IDENTITY_UNAVAILABLE. {}", IDENTITY_UNAVAILABLE);
        degraded = unavailable;
        return observed;
    }

    private static List<DisplayObservation> awtScreens() {
        var devices = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
        return Arrays.stream(devices).map(device -> {
            var graphics = device.getDefaultConfiguration();
            var mode = device.getDisplayMode();
            var scale = graphics.getDefaultTransform();
            return new DisplayObservation(device.getIDstring(), graphics.getBounds(), device.getIDstring(),
                    mode.getWidth(), mode.getHeight(), scale.getScaleX(), scale.getScaleY(), Optional.empty(), Optional.empty());
        }).toList();
    }

    static List<DisplayObservation> correlate(List<DisplayObservation> screens, List<NativeScreen> nativeScreens) {
        var pathCounts = nativeScreens.stream().flatMap(screen -> screen.targets().stream()).collect(
                java.util.stream.Collectors.groupingBy(Target::normalizedPath, java.util.stream.Collectors.counting()));
        var screenCounts = screens.stream().map(WindowsDisplayInventory::pixelBounds).collect(
                java.util.stream.Collectors.groupingBy(java.util.function.Function.identity(), java.util.stream.Collectors.counting()));
        return screens.stream().map(screen -> {
            var bounds = pixelBounds(screen);
            if (screenCounts.get(bounds) != 1) return screen;
            var candidates = nativeScreens.stream().filter(candidate -> candidate.pixelBounds().equals(bounds)).toList();
            if (candidates.size() != 1 || candidates.getFirst().targets().size() != 1) return screen;
            var target = candidates.getFirst().targets().getFirst();
            var path = target.normalizedPath();
            var identity = !path.isEmpty() && pathCounts.get(path) == 1 ? Optional.of(toId(path)) : Optional.<DisplayId>empty();
            var label = target.label().isBlank() ? screen.label() : target.label();
            return new DisplayObservation(screen.screenKey(), screen.logicalBounds(), label, screen.pixelWidth(),
                    screen.pixelHeight(), screen.scaleX(), screen.scaleY(), screen.physicalMillimetres(), identity);
        }).toList();
    }

    private static Rectangle pixelBounds(DisplayObservation screen) {
        // Windows AWT uses desktop pixel origins and scales each display's dimensions locally.
        var bounds = screen.logicalBounds();
        return new Rectangle(bounds.x, bounds.y, screen.pixelWidth(), screen.pixelHeight());
    }

    private static DisplayId toId(String path) {
        try {
            var hash = MessageDigest.getInstance("SHA-256").digest(path.getBytes(StandardCharsets.UTF_8));
            return new DisplayId("windows-monitor:" + HexFormat.of().formatHex(hash));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    record NativeScreen(Rectangle pixelBounds, List<Target> targets) {}
    record Target(String devicePath, String label) {
        String normalizedPath() { return devicePath.strip().toLowerCase(Locale.ROOT); }
    }

    private static List<NativeScreen> readNativeScreens() {
        var user = Native.load("user32", User32.class);
        if (user.GetSystemMetrics(0x1000) != 0) return List.of(); // SM_REMOTESESSION
        var previousDpi = user.SetThreadDpiAwarenessContext(Pointer.createConstant(-4L)); // Per-monitor aware V2
        if (previousDpi == null) return List.of();
        try {
            var screens = new ArrayList<NativeScreen>();
            boolean enumerated = user.EnumDisplayMonitors(null, null, (monitor, _, _, _) -> {
                var info = new MonitorInfo();
                if (!user.GetMonitorInfoW(monitor, info)) return 0;
                screens.add(new NativeScreen(rectangle(info.monitor), readTargets(user, Native.toString(info.name))));
                return 1;
            }, null);
            return enumerated ? List.copyOf(screens) : List.of();
        } finally {
            user.SetThreadDpiAwarenessContext(previousDpi);
        }
    }

    private static Rectangle rectangle(int[] rect) {
        return new Rectangle(rect[0], rect[1], rect[2] - rect[0], rect[3] - rect[1]);
    }

    private static List<Target> readTargets(User32 user, String source) {
        var targets = new ArrayList<Target>();
        var name = new WString(source);
        for (int index = 0; ; index++) {
            var device = new DisplayDevice();
            if (!user.EnumDisplayDevicesW(name, index, device, 1)) break; // EDD_GET_DEVICE_INTERFACE_NAME
            if ((device.flags & 1) != 0) { // DISPLAY_DEVICE_ACTIVE
                targets.add(new Target(Native.toString(device.id), Native.toString(device.label)));
            }
        }
        return targets;
    }

    public interface User32 extends StdCallLibrary {
        interface MonitorCallback extends StdCallCallback {
            int invoke(Pointer monitor, Pointer deviceContext, Pointer rect, Pointer data);
        }

        boolean EnumDisplayMonitors(Pointer dc, Pointer rect, MonitorCallback callback, Pointer data);
        boolean GetMonitorInfoW(Pointer monitor, MonitorInfo info);
        boolean EnumDisplayDevicesW(WString source, int index, DisplayDevice device, int flags);
        int GetSystemMetrics(int index);
        Pointer SetThreadDpiAwarenessContext(Pointer context);
    }

    @Structure.FieldOrder({"size", "monitor", "work", "flags", "name"})
    public static class MonitorInfo extends Structure {
        public int size;
        public int[] monitor = new int[4];
        public int[] work = new int[4];
        public int flags;
        public char[] name = new char[32];

        public MonitorInfo() { size = size(); }
    }

    @Structure.FieldOrder({"size", "name", "label", "flags", "id", "key"})
    public static class DisplayDevice extends Structure {
        public int size;
        public char[] name = new char[32];
        public char[] label = new char[128];
        public int flags;
        public char[] id = new char[128];
        public char[] key = new char[128];

        public DisplayDevice() { size = size(); }
    }
}
