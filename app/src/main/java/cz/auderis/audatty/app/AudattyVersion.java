package cz.auderis.audatty.app;

import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine.IVersionProvider;

import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

@Slf4j
public final class AudattyVersion implements IVersionProvider {

    private static final String VALUE = buildProperty("version");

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

    static String buildDate() {
        return buildProperty("buildDate");
    }

    private static String buildProperty(String key) {
        try {
            return ResourceBundle.getBundle("cz.auderis.audatty.buildinfo.app.version", Locale.ROOT)
                                 .getString(key);
        } catch (MissingResourceException exception) {
            log.warn("Audatty build property {} is unavailable (BUILD_VERSION_MISSING). Rebuild Audatty with the Gradle wrapper.", key);
            return "unknown";
        }
    }
}
