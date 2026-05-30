package cz.auderis.audatty.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Loads virtual server definitions from an OpenSSH client configuration file.
 */
public final class SshConfigVirtualSource {

    private final Path path;

    public SshConfigVirtualSource(Path path) {
        this.path = path;
    }

    /**
     * Creates a source for the current user's default OpenSSH config file.
     */
    public static SshConfigVirtualSource userDefault() {
        return new SshConfigVirtualSource(Path.of(System.getProperty("user.home"), ".ssh", "config"));
    }

    /**
     * Loads all supported host entries from the configured file.
     */
    public List<SshConfigHost> load() throws IOException {
        if (!Files.exists(path)) {
            return List.of();
        }
        return SshConfigParser.parse(Files.readString(path));
    }
}
