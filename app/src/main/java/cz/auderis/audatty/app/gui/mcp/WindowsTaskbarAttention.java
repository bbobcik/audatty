package cz.auderis.audatty.app.gui.mcp;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.win32.StdCallLibrary;

import java.awt.Window;

/** Windows taskbar attention via winuser.h FlashWindowEx. */
public final class WindowsTaskbarAttention {
    private static final int FLASHW_STOP = 0;
    private static final int FLASHW_TRAY = 2;
    private static final int FLASHW_TIMERNOFG = 12;
    private static final User32 USER32 = Native.load("user32", User32.class);
    private static final java.util.Set<Window> PERSISTENT =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

    private WindowsTaskbarAttention() {}

    static void start(Window window) {
        flash(window, FLASHW_TRAY | FLASHW_TIMERNOFG);
        PERSISTENT.add(window);
    }

    static void stop(Window window) {
        PERSISTENT.remove(window);
        flash(window, FLASHW_STOP);
    }

    public static void pulse(Window window) {
        if (!PERSISTENT.contains(window)) flash(window, FLASHW_TRAY, 4);
    }

    private static void flash(Window window, int flags) {
        flash(window, flags, 0);
    }

    private static void flash(Window window, int flags, int count) {
        var info = new FlashInfo();
        info.size = info.size();
        info.hwnd = Native.getWindowPointer(window);
        info.flags = flags;
        info.count = count;
        USER32.FlashWindowEx(info);
    }

    public interface User32 extends StdCallLibrary {
        boolean FlashWindowEx(FlashInfo info);
    }

    @Structure.FieldOrder({"size", "hwnd", "flags", "count", "timeout"})
    public static final class FlashInfo extends Structure {
        public int size;
        public Pointer hwnd;
        public int flags;
        public int count;
        public int timeout;
    }
}
