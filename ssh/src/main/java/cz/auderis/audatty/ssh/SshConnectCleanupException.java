package cz.auderis.audatty.ssh;

import java.io.IOException;

/** A connection failed before delivering a handle and its resources could not all be released. */
public final class SshConnectCleanupException extends IOException {
    private static final long serialVersionUID = 1L;
    private final SshRouteException routeFailure;

    public SshConnectCleanupException(Throwable connectionFailure, Throwable cleanupFailure) {
        this(connectionFailure, cleanupFailure, SshRouteException.fromConnectionFailure(connectionFailure));
    }

    private SshConnectCleanupException(Throwable connectionFailure, Throwable cleanupFailure, SshRouteException routeFailure) {
        super("Releasing resources after an SSH connection failed", routeFailure == null ? cleanupFailure : null);
        this.routeFailure = routeFailure;
        addSuppressed(routeFailure == null ? connectionFailure : routeFailure);
    }

    SshRouteException routeFailure() {
        return routeFailure;
    }
}
