package cz.auderis.audatty.app;

import cz.auderis.audatty.ssh.SshAuthenticationException;
import cz.auderis.audatty.ssh.SshRouteException;

import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.InvalidPathException;

/**
 * Provides user diagnostic mapper behavior for desktop application code.
 */

public final class UserDiagnosticMapper {

    /**
     * Maps the input into a map result.
     */
    public UserDiagnostic map(Throwable failure) {
        Throwable root = rootCause(failure);
        var route = SshRouteException.fromConnectionFailure(root);
        if (route != null) {
            String title = route.stage() == SshRouteException.Stage.CANCELLED ? "SSH Route Cancelled" : "SSH Route Failure";
            return new UserDiagnostic(title, route.getMessage());
        }
        String detail = root.getMessage() == null || root.getMessage()
                                                         .isBlank()
                ? root.getClass()
                      .getSimpleName()
                : root.getMessage();
        if (root instanceof SshRouteException route) {
            return new UserDiagnostic("SSH Route Failure", route.getMessage());
        } else if (root instanceof UnknownHostException) {
            return new UserDiagnostic("Network Failure", "Host could not be resolved: " + detail);
        } else if (root instanceof ConnectException) {
            return new UserDiagnostic("Network Failure", "Connection could not be opened: " + detail);
        } else if (root instanceof NoRouteToHostException) {
            return new UserDiagnostic("Network Failure", "No route to host: " + detail);
        } else if (root instanceof SocketTimeoutException) {
            return new UserDiagnostic("Network Failure", "Connection timed out: " + detail);
        } else if (root instanceof SecurityException) {
            return new UserDiagnostic("Host-Key Failure", detail);
        } else if (root instanceof InvalidPathException) {
            return new UserDiagnostic("Private-Key Failure", detail);
        } else if (root instanceof SshAuthenticationException) {
            return new UserDiagnostic("Authentication Failure", detail);
        } else if (root instanceof IOException) {
            return new UserDiagnostic("SSH Failure", detail);
        }
        return new UserDiagnostic("Connection Failure", root.getClass()
                                                            .getSimpleName() + ": " + detail);
    }

    /**
     * Coordinates the root cause helper behavior for the surrounding workflow.
     */
    private Throwable rootCause(Throwable failure) {
        Throwable result = failure;
        while (SshRouteException.fromConnectionFailure(result) == null
                && result.getCause() != null && result.getCause() != result) {
            result = result.getCause();
        }
        return result;
    }

    /**
     * Maps the input into a map message result.
     */
    public UserDiagnostic mapMessage(String message) {
        if (message == null || message.isBlank()) {
            return new UserDiagnostic("Connection Failure", "The SSH session reported a failure.");
        }
        String lower = message.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("auth") || lower.contains("password")) {
            return new UserDiagnostic("Authentication Failure", message);
        }
        if (lower.contains("host key") || lower.contains("known_hosts")) {
            return new UserDiagnostic("Host-Key Failure", message);
        }
        if (lower.contains("private key") || lower.contains("key file")) {
            return new UserDiagnostic("Private-Key Failure", message);
        }
        if (lower.contains("channel")) {
            return new UserDiagnostic("Channel Failure", message);
        }
        return new UserDiagnostic("Connection Failure", message);
    }
}
