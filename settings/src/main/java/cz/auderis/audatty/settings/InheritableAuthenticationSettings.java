package cz.auderis.audatty.settings;

/**
 * Carries inheritable authentication settings data across persisted settings boundaries.
 */

public record InheritableAuthenticationSettings(
        SavedServerAuthentication authentication,
        String privateKeyFile
) {

    public InheritableAuthenticationSettings {
        if (privateKeyFile == null) {
            privateKeyFile = "";
        }
    }

    /**
     * Handles the empty operation.
     */
    public static InheritableAuthenticationSettings empty() {
        return new InheritableAuthenticationSettings(null, "");
    }

    /**
     * Handles the apply to operation.
     */
    public InheritableAuthenticationSettings applyTo(InheritableAuthenticationSettings base) {
        InheritableAuthenticationSettings fallback = base == null
                ? new InheritableAuthenticationSettings(SavedServerAuthentication.PASSWORD, "")
                : base;
        return new InheritableAuthenticationSettings(
                authentication == null ? fallback.authentication() : authentication,
                privateKeyFile.isBlank() ? fallback.privateKeyFile() : privateKeyFile);
    }
}
