package cz.auderis.audatty.app;

import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine.IVersionProvider;

import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

@Slf4j
public final class AudattyVersion implements IVersionProvider {

    private static final String VALUE = loadVersion();

    static String value() {
        return VALUE;
    }

    static String displayName() {
        return "Audatty " + VALUE;
    }

    @Override
    public String[] getVersion() {
        return new String[]{displayName()};
    }

    private static String loadVersion() {
        try {
            return ResourceBundle.getBundle("cz.auderis.audatty.buildinfo.app.version", Locale.ROOT)
                                 .getString("version");
        } catch (MissingResourceException exception) {
            log.warn("Audatty build version is unavailable (BUILD_VERSION_MISSING). Rebuild Audatty with the Gradle wrapper.");
            return "unknown";
        }
    }
}
