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
}
