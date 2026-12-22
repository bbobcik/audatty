package cz.auderis.audatty.app.diagnostics;

/**
 * Carries user diagnostic data across desktop application boundaries.
 */

public record UserDiagnostic(String title, String message, String safeLogMessage) {
    public UserDiagnostic(String title, String message) {
        this(title, message, "See the session diagnostic for details.");
    }

    public static UserDiagnostic safe(String title, String message) {
        return new UserDiagnostic(title, message, message);
    }

    public UserDiagnostic {
        if (title == null || title.isBlank()) {
            title = "Connection Error";
        }
        if (message == null || message.isBlank()) {
            message = "The connection failed. See logs for details.";
        }
    }

    /** The help surface for this kind of failure. */
    public String helpSurface() {
        return switch (title) {
            case "Network Failure" -> "failure.network";
            case "Authentication Failure", "Private-Key Failure" -> "failure.authentication";
            case "Host-Key Failure" -> "failure.host-key";
            case "Port Forwarding Failure" -> "failure.forwarding";
            case "SSH Route Failure", "SSH Route Cancelled" -> "failure.route";
            case "SSH Configuration" -> "failure.configuration";
            case "Desktop sudo" -> "failure.sudo";
            default -> "session.failure";
        };
    }
}
