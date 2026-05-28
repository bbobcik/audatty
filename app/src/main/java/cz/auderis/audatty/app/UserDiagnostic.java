package cz.auderis.audatty.app;

public record UserDiagnostic(String title, String message) {

    public UserDiagnostic {
        if (title == null || title.isBlank()) {
            title = "Connection Error";
        }
        if (message == null || message.isBlank()) {
            message = "The connection failed. See logs for details.";
        }
    }
}
