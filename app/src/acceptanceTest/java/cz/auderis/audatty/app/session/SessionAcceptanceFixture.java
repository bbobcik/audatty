package cz.auderis.audatty.app.session;

import java.time.Duration;

/** Acceptance-only access to bounded runtime instrumentation. */
public final class SessionAcceptanceFixture {
    public static boolean awaitInputWritten(TerminalSessionCoordinator session, Duration timeout) throws InterruptedException {
        return session.awaitInputWritten(timeout);
    }
    public static int outputHighWaterBytes(TerminalSessionCoordinator session) {
        return session.outputHighWaterBytes();
    }
    private SessionAcceptanceFixture() {}
}
