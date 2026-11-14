package cz.auderis.audatty.app;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/** Runs the real command and exposes a deterministic readiness and close handshake to process tests. */
public final class DesktopProcessOwner {
    public static void main(String[] args) throws Exception {
        var finished = CompletableFuture.supplyAsync(() -> AudattyApplication.execute());
        JFrame[] found = new JFrame[1];
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (found[0] == null && System.nanoTime() < deadline && !finished.isDone()) {
            SwingUtilities.invokeAndWait(() -> {
                for (Window window : Window.getWindows()) {
                    if (window instanceof JFrame frame && frame.isShowing()) found[0] = frame;
                }
            });
            if (found[0] == null) Thread.sleep(50);
        }
        if (found[0] == null) throw new IllegalStateException("Desktop did not become ready");
        System.out.println("READY");
        System.out.flush();
        System.in.read();
        SwingUtilities.invokeAndWait(() -> found[0].dispatchEvent(new WindowEvent(found[0], WindowEvent.WINDOW_CLOSING)));
        if (finished.get(30, TimeUnit.SECONDS) != 0) throw new IllegalStateException("Desktop failed");
    }
}
