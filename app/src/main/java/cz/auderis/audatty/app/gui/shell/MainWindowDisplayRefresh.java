package cz.auderis.audatty.app.gui.shell;

import com.sun.jna.Native;
import com.sun.jna.Platform;
import com.sun.jna.Pointer;
import com.sun.jna.win32.StdCallLibrary;
import lombok.extern.slf4j.Slf4j;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;

/** Refreshes the main window after its geometry or display configuration changes. */
@Slf4j
public final class MainWindowDisplayRefresh {
    private static final int RDW_INVALIDATE = 0x0001;
    private static final int RDW_FRAME = 0x0400;

    private final JFrame frame;
    private final Timer timer = new Timer(120, event -> redraw());
    private boolean captionRedrawFailed;

    public MainWindowDisplayRefresh(JFrame frame) {
        this.frame = frame;
        timer.setRepeats(false);
        frame.addPropertyChangeListener("graphicsConfiguration", event -> SwingUtilities.invokeLater(this::schedule));
        frame.addComponentListener(new ComponentAdapter() {
            @Override public void componentResized(ComponentEvent event) { schedule(); }
        });
    }

    public void schedule() {
        if (frame.isShowing()) timer.restart();
    }

    private void redraw() {
        if (!frame.isShowing()) return;
        var menuBar = frame.getJMenuBar();
        if (menuBar != null) menuBar.revalidate();
        frame.revalidate();
        frame.repaint();
        if (!Platform.isWindows() || frame.isUndecorated()) return;

        boolean failed = !requestWindowsCaptionRedraw();
        if (failed && !captionRedrawFailed) {
            log.warn("Refresh main window reason=WINDOW_TITLE_REDRAW_UNAVAILABLE. Windows will handle the next title bar update.");
        }
        captionRedrawFailed = failed;
    }

    private boolean requestWindowsCaptionRedraw() {
        try {
            var handle = Native.getWindowPointer(frame);
            return handle != null && User32.INSTANCE.RedrawWindow(handle, null, null, RDW_INVALIDATE | RDW_FRAME);
        } catch (IllegalStateException | LinkageError unavailable) {
            return false;
        }
    }

    public interface User32 extends StdCallLibrary {
        User32 INSTANCE = Native.load("user32", User32.class);

        boolean RedrawWindow(Pointer window, Pointer updateRectangle, Pointer updateRegion, int flags);
    }
}
