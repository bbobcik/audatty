package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.io.InterruptedIOException;

/** Contains the reviewed endpoint and sanitized failure stage within the selected route. */
public final class SshRouteException extends IOException {
    private static final long serialVersionUID = 1L;

    public enum Stage { REVIEW, TRANSPORT, HOST_KEY, AUTHENTICATION, FORWARDING, CANCELLED }

    private final int hopIndex;
    private final Stage stage;

    SshRouteException(String route, int hopIndex, SshReviewedRoute.Hop hop, Stage stage) {
        super("SSH route " + route + " failed at hop " + (hopIndex + 1) + " (" + hop + "): " + stage);
        this.hopIndex = hopIndex;
        this.stage = stage;
    }

    public int hopIndex() { return hopIndex; }
    public Stage stage() { return stage; }

    static boolean cancelled(IOException failure) {
        return Thread.currentThread().isInterrupted() || failure instanceof InterruptedIOException;
    }
}
