package cz.auderis.audatty.app;

import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;

import javax.swing.Timer;
import java.awt.Window;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/** Observes the Windows workstation from the application's interactive session. */
final class VaultScreenLock {
    private static final int CURRENT_SESSION = -1;
    private static final int WTS_SESSION_INFO_EX = 25;
    private static final int SESSION_FLAGS_OFFSET = 16;
    private static final int SESSION_LOCKED = 0;

    private VaultScreenLock() {}

    static void install(Window owner, SensitiveTextVault vault) {
        if (!Platform.isWindows()) return;
        WtsApi api;
        try {
            api = Native.load("Wtsapi32", WtsApi.class);
        } catch (LinkageError | RuntimeException unavailable) {
            org.slf4j.LoggerFactory.getLogger(VaultScreenLock.class)
                    .warn("Windows vault screen-lock monitor unavailable");
            return;
        }
        var timer = new Timer(500, event -> {
            if (vault.isUnlocked() && locked(api)) vault.lock();
        });
        owner.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent event) { timer.stop(); }
        });
        timer.start();
    }

    private static boolean locked(WtsApi api) {
        var buffer = new PointerByReference();
        var size = new IntByReference();
        if (!api.WTSQuerySessionInformationW(null, CURRENT_SESSION, WTS_SESSION_INFO_EX, buffer, size)) return false;
        var result = buffer.getValue();
        if (result == null) return false;
        try {
            // WTSINFOEXW has an aligned level-1 union at offset 8, followed by SessionId, SessionState, and SessionFlags.
            return size.getValue() >= SESSION_FLAGS_OFFSET + Integer.BYTES && result.getInt(0) == 1
                    && result.getInt(SESSION_FLAGS_OFFSET) == SESSION_LOCKED;
        } finally {
            api.WTSFreeMemory(result);
        }
    }

    public interface WtsApi extends StdCallLibrary {
        boolean WTSQuerySessionInformationW(Pointer server, int sessionId, int information,
                                            PointerByReference buffer, IntByReference size);
        void WTSFreeMemory(Pointer memory);
    }
}
