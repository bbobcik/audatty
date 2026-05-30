package cz.auderis.audatty.test;

import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;

/**
 * Provides swing test support behavior for test support code.
 */

public final class SwingTestSupport {

    private SwingTestSupport() {
    }

    /**
     * Runs the run on edt and wait operation and returns its result.
     */
    public static void runOnEdtAndWait(Runnable action) {
        try {
            SwingUtilities.invokeAndWait(action);
        } catch (InterruptedException exception) {
            Thread.currentThread()
                  .interrupt();
            throw new AssertionError("Interrupted while waiting for Swing event dispatch thread", exception);
        } catch (InvocationTargetException exception) {
            throw new AssertionError("Swing event dispatch thread action failed", exception.getCause());
        }
    }
}
