package cz.auderis.audatty.settings;

import java.util.function.Consumer;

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
        return applyTo(base, field -> { });
    }

    InheritableAuthenticationSettings applyTo(InheritableAuthenticationSettings base, Consumer<ConnectionSettingField> overridden) {
        InheritableAuthenticationSettings fallback = base == null
                ? new InheritableAuthenticationSettings(SavedServerAuthentication.PASSWORD, "")
                : base;
        if (authentication != null) overridden.accept(ConnectionSettingField.AUTHENTICATION);
        if (!privateKeyFile.isBlank()) overridden.accept(ConnectionSettingField.PRIVATE_KEY_FILE);
        return new InheritableAuthenticationSettings(
                authentication == null ? fallback.authentication() : authentication,
                privateKeyFile.isBlank() ? fallback.privateKeyFile() : privateKeyFile);
    }
}
