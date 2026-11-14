package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.io.InterruptedIOException;

/** Reports which stage and hop failed without exposing route inputs. */
public final class SshRouteException extends IOException {
    private static final long serialVersionUID = 1L;

    public enum Stage {
        REVIEW("route review"),
        TRANSPORT("SSH connection setup"),
        HOST_KEY("host-key verification"),
        AUTHENTICATION("authentication"),
        FORWARDING("opening the connection from the previous hop"),
        CHANNEL("opening the shell channel"),
        CANCELLED("cancellation");

        private final String description;

        Stage(String description) {
            this.description = description;
        }
    }

    private final int hopIndex;
    private final Stage stage;

    SshRouteException(int hopIndex, Stage stage) {
        super(stage == Stage.CANCELLED
                ? "SSH route cancelled at hop " + (hopIndex + 1) + "."
                : "SSH route failed at hop " + (hopIndex + 1) + " during " + stage.description + ".");
        this.hopIndex = hopIndex;
        this.stage = stage;
    }

    public int hopIndex() { return hopIndex; }
    public Stage stage() { return stage; }

    // Cleanup may fail after the original route failure, without changing its hop or stage.
    public static SshRouteException fromConnectionFailure(Throwable failure) {
        return switch (failure) {
            case SshRouteException route -> route;
            case SshConnectCleanupException cleanup -> cleanup.routeFailure();
            case null, default -> null;
        };
    }

    static boolean cancelled(IOException failure) {
        return Thread.currentThread().isInterrupted() || failure instanceof InterruptedIOException;
    }
}
