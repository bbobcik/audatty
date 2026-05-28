package cz.auderis.audatty.settings;

public record InheritableAuthenticationSettings(
        SavedServerAuthentication authentication,
        String privateKeyFile
) {

    public InheritableAuthenticationSettings {
        if (privateKeyFile == null) {
            privateKeyFile = "";
        }
    }

    public static InheritableAuthenticationSettings empty() {
        return new InheritableAuthenticationSettings(null, "");
    }

    public InheritableAuthenticationSettings applyTo(InheritableAuthenticationSettings base) {
        InheritableAuthenticationSettings fallback = base == null
                ? new InheritableAuthenticationSettings(SavedServerAuthentication.PASSWORD, "")
                : base;
        return new InheritableAuthenticationSettings(
                authentication == null ? fallback.authentication() : authentication,
                privateKeyFile.isBlank() ? fallback.privateKeyFile() : privateKeyFile);
    }
}
