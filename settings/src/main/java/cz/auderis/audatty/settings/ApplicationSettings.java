package cz.auderis.audatty.settings;

public record ApplicationSettings(
        String applicationName,
        String lastHost,
        int lastPort,
        String lastUsername,
        String lastPrivateKeyFile,
        int scrollbackSize
) {

    public ApplicationSettings {
        if (applicationName == null || applicationName.isBlank()) {
            throw new IllegalArgumentException("Application name must be specified");
        }
        if (lastHost == null) {
            lastHost = "";
        }
        if (lastPort <= 0 || lastPort > 65_535) {
            throw new IllegalArgumentException("Last SSH port must be between 1 and 65535");
        }
        if (lastUsername == null) {
            lastUsername = "";
        }
        if (lastPrivateKeyFile == null) {
            lastPrivateKeyFile = "";
        }
        if (scrollbackSize < 0) {
            throw new IllegalArgumentException("Scrollback size must not be negative");
        }
    }

    public static ApplicationSettings defaults() {
        return new ApplicationSettings("Audatty", "", 22, "", "", 1_000);
    }
}
