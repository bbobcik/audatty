package cz.auderis.audatty.app;

import java.nio.file.Path;

/**
 * Centralizes filesystem locations owned by the desktop application.
 */
public final class ApplicationPaths {

    private ApplicationPaths() {
    }

    /**
     * Returns the user-specific Audatty configuration and runtime data directory.
     */
    public static Path audattyHome() {
        final String userHome = System.getProperty("user.home");
        return Path.of(userHome, ".audatty");
    }
}
