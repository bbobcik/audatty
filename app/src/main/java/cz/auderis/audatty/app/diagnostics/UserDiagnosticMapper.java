package cz.auderis.audatty.app.diagnostics;

import cz.auderis.audatty.ssh.SshAuthenticationException;
import cz.auderis.audatty.ssh.SshConnectionConfigurationException;
import cz.auderis.audatty.ssh.SshForwardingStartupException;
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
            String guidance = switch (route.stage()) {
                case CANCELLED -> "";
                case REVIEW -> " Review that hop's saved destination and route, then try again.";
                case HOST_KEY -> " Verify that hop's fingerprint with your administrator before retrying.";
                case AUTHENTICATION -> " Check the account and credential selected for that hop, then retry.";
                case FORWARDING -> " Check that the previous hop can reach the next host and permits SSH forwarding.";
                case CHANNEL -> " Check that the destination permits an interactive shell before retrying.";
                case TRANSPORT -> " Check network or VPN access to that hop, then retry.";
            };
            return route.stage() == SshRouteException.Stage.CANCELLED
                    ? new UserDiagnostic(title, route.getMessage()) : UserDiagnostic.safe(title, route.getMessage() + guidance);
        }
        if (root instanceof SshConnectionConfigurationException configuration) {
            return UserDiagnostic.safe("SSH Configuration", configuration.getMessage());
        }
        if (root instanceof SshForwardingStartupException forwarding) {
            return new UserDiagnostic("Port Forwarding Failure", "Forwarding rule '" + forwarding.ruleName() + "'. "
                    + forwarding.getMessage(), forwarding.getMessage());
        }
        String detail = root.getMessage() == null || root.getMessage()
                                                         .isBlank()
                ? root.getClass()
                      .getSimpleName()
                : root.getMessage();
        if (root instanceof UnknownHostException) {
            return UserDiagnostic.safe("Network Failure", "The SSH host name could not be resolved. Check the profile's host name, DNS, and VPN connection, then retry.");
        } else if (root instanceof ConnectException) {
            return UserDiagnostic.safe("Network Failure", "The SSH connection could not be opened. Check the configured port, server availability, and network or VPN access, then retry.");
        } else if (root instanceof NoRouteToHostException) {
            return UserDiagnostic.safe("Network Failure", "There is no route to the SSH host. Check the network, VPN, or selected route, then retry.");
        } else if (root instanceof SocketTimeoutException) {
            return UserDiagnostic.safe("Network Failure", "The SSH connection timed out. Check the network or VPN and server availability, then retry.");
        } else if (root instanceof SecurityException) {
            return new UserDiagnostic("Host-Key Failure", detail);
        } else if (root instanceof InvalidPathException) {
            return new UserDiagnostic("Private-Key Failure", detail);
        } else if (root instanceof SshAuthenticationException) {
            return UserDiagnostic.safe("Authentication Failure", detail + ". Check the account and selected authentication method before retrying.");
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
            return interruptedSession();
        }
        if ("SSH transport cleanup failed".equals(message)) {
            return UserDiagnostic.safe("Connection Cleanup Failed", "Audatty could not release the SSH connection. Close this session before opening a new one.");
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

    public UserDiagnostic interruptedSession() {
        return UserDiagnostic.safe("Connection Failure",
                "The SSH session ended with an error. Check the connection and reconnect. Verify the last command's outcome before repeating it.");
    }
}
