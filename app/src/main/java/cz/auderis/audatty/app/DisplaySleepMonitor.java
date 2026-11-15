package cz.auderis.audatty.app;

import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import lombok.extern.slf4j.Slf4j;

import javax.swing.SwingUtilities;
import java.awt.Desktop;
import java.awt.Window;
import java.awt.desktop.ScreenSleepEvent;
import java.awt.desktop.ScreenSleepListener;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Delivers display power changes to the EDT. */
@Slf4j
final class DisplaySleepMonitor {
    private DisplaySleepMonitor() {}

    static void install(Window owner, Consumer<Boolean> sleeping) {
        var open = new AtomicBoolean(true);
        Consumer<Boolean> update = value -> SwingUtilities.invokeLater(() -> {
            if (open.get()) sleeping.accept(value);
        });
        Runnable unregister = null;
        try {
            unregister = desktop(update);
        } catch (UnsupportedOperationException | SecurityException unavailable) {
            log.debug("Desktop screen sleep listener could not be registered");
        }
        if (unregister == null && Platform.isWindows()) {
            try {
                unregister = windows(update);
            } catch (LinkageError | RuntimeException unavailable) {
                log.debug("Windows display sleep listener could not be registered");
            }
        }
        if (unregister == null) {
            log.info("Display sleep notifications are unavailable. Use When Unattended or Hold Shell to protect this session.");
            return;
        }
        var registration = unregister;
        owner.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) {
                if (open.getAndSet(false)) registration.run();
            }
        });
        log.info("Display sleep notifications registered");
    }

    private static Runnable desktop(Consumer<Boolean> update) {
        if (!Desktop.isDesktopSupported()) return null;
        var desktop = Desktop.getDesktop();
        if (!desktop.isSupported(Desktop.Action.APP_EVENT_SCREEN_SLEEP)) return null;
        var listener = new ScreenSleepListener() {
            @Override public void screenAboutToSleep(ScreenSleepEvent event) { update.accept(true); }
            @Override public void screenAwoke(ScreenSleepEvent event) { update.accept(false); }
        };
        desktop.addAppEventListener(listener);
        return () -> desktop.removeAppEventListener(listener);
    }

    private static Runnable windows(Consumer<Boolean> update) {
        var api = Native.load("PowrProf", PowerApi.class);
        var handle = new PointerByReference();
        var parameters = new Subscription();
        parameters.callback = (ignored, event, setting) -> {
            // PBT_POWERSETTINGCHANGE carries GUID, DWORD DataLength, then DWORD display state.
            if (event == 0x8013 && setting != null && setting.getInt(16) == Integer.BYTES) {
                update.accept(setting.getInt(20) == 0);
            }
            return 0;
        };
        // Retain the callback for the lifetime of the native registration.
        if (api.PowerSettingRegisterNotification(new SessionDisplayGuid(), 2, parameters, handle) != 0) return null;
        return () -> {
            int result = api.PowerSettingUnregisterNotification(handle.getValue());
            java.lang.ref.Reference.reachabilityFence(parameters);
            if (result != 0) log.warn("Windows did not release the display sleep registration code={}", result);
        };
    }

    @Structure.FieldOrder({"a", "b", "c", "d"})
    public static class SessionDisplayGuid extends Structure {
        public int a = 0x2b84c20e;
        public short b = (short) 0xad23;
        public short c = 0x4ddf;
        public byte[] d = {(byte) 0x93, (byte) 0xdb, 0x05, (byte) 0xff, (byte) 0xbd, 0x7e, (byte) 0xfc, (byte) 0xa5};
    }

    @Structure.FieldOrder({"callback", "context"})
    public static class Subscription extends Structure {
        public PowerCallback callback;
        public Pointer context;
    }

    public interface PowerCallback extends StdCallLibrary.StdCallCallback {
        int invoke(Pointer context, int event, Pointer setting);
    }

    public interface PowerApi extends StdCallLibrary {
        int PowerSettingRegisterNotification(SessionDisplayGuid setting, int flags, Subscription recipient,
                                             PointerByReference handle);
        int PowerSettingUnregisterNotification(Pointer handle);
    }
}
