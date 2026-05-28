package cz.auderis.audatty.settings;

public record ApplicationSettings(String applicationName) {

    public static ApplicationSettings defaults() {
        return new ApplicationSettings("Audatty");
    }
}
