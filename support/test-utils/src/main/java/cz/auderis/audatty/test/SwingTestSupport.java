package cz.auderis.audatty.test;

import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;

public final class SwingTestSupport {

    private SwingTestSupport() {
    }

    public static void runOnEdtAndWait(Runnable action) {
        try {
            SwingUtilities.invokeAndWait(action);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while waiting for Swing event dispatch thread", exception);
        } catch (InvocationTargetException exception) {
            throw new AssertionError("Swing event dispatch thread action failed", exception.getCause());
        }
    }
}
