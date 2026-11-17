package cz.auderis.audatty.ssh;

import java.io.IOException;
import java.net.BindException;
import java.net.SocketTimeoutException;

/** Safe detail for a forwarding listener that could not start. */
public final class SshForwardingStartupException extends IOException {
    private static final long serialVersionUID = 1L;
    private final String ruleName;

    SshForwardingStartupException(String ruleName, Reason reason) {
        super("A required forwarding rule could not start, so the SSH connection was aborted. " + reason.guidance());
        this.ruleName = ruleName;
    }

    public String ruleName() {
        return ruleName;
    }

    enum Reason {
        LISTEN_ADDRESS_UNAVAILABLE("Check whether the listen address is available and the listen port is free, then reconnect."),
        STARTUP_TIMEOUT("Check the SSH server and network connection, then reconnect."),
        STARTUP_FAILED("Check the forwarding rule and the SSH server's forwarding permissions, then reconnect.");

        private final String guidance;

        Reason(String guidance) {
            this.guidance = guidance;
        }

        String guidance() {
            return guidance;
        }

        static Reason from(Throwable failure) {
            if (failure instanceof BindException || failure != null && failure.getCause() instanceof BindException) {
                return LISTEN_ADDRESS_UNAVAILABLE;
            }
            if (failure instanceof SocketTimeoutException || failure != null && failure.getCause() instanceof SocketTimeoutException) {
                return STARTUP_TIMEOUT;
            }
            return STARTUP_FAILED;
        }
    }
}
