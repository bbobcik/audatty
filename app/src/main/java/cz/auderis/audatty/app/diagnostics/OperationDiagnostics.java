package cz.auderis.audatty.app.diagnostics;

import cz.auderis.audatty.ssh.SshConnectionConfigurationException;
import org.slf4j.Logger;

import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.CompletionException;

/** Publishes application-authored guidance without logging arbitrary exception messages. */
public final class OperationDiagnostics {
    private OperationDiagnostics() {}

    public static String report(Logger logger, String operation, String reason, String guidance) {
        logger.warn("{} failed reason={}. {}", operation, reason, guidance);
        return guidance;
    }

    public static String forFailure(Logger logger, String operation, Throwable failure, String fallback) {
        Throwable cause = failure;
        while ((cause instanceof ExecutionException || cause instanceof CompletionException) && cause.getCause() != null) {
            cause = cause.getCause();
        }
        if (cause instanceof SshConnectionConfigurationException configuration) {
            return report(logger, operation, configuration.reason(), configuration.getMessage());
        }
        String guidance = switch (cause) {
            case UnknownHostException ignored -> "The host name could not be resolved. Check the host name and DNS or VPN connection, then retry.";
            case NoRouteToHostException ignored -> "The host could not be reached. Check the network, VPN, or selected SSH route, then retry.";
            case ConnectException ignored -> "The connection could not be opened. Check the configured port, the service, and network or VPN access, then retry.";
            case SocketTimeoutException ignored -> "The operation timed out. Check network or VPN access and server availability, then retry.";
            case AccessDeniedException ignored -> "Access was denied. Check permissions or choose another location, then retry.";
            case FileAlreadyExistsException ignored -> "The destination already exists. Choose a new file name or another directory.";
            case NoSuchFileException ignored -> "A required file or directory is missing. Check the location and try again.";
            case cz.auderis.audatty.ssh.SshAuthenticationException ignored ->
                    "SSH authentication failed. Check the account and authentication method selected for this profile, then retry.";
            default -> fallback;
        };
        return report(logger, operation, cause.getClass().getSimpleName(), guidance);
    }
}
