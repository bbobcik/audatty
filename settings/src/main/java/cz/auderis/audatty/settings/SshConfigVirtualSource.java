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
        final String userHome = System.getProperty("user.home");
        final Path sshConfigPath = Path.of(userHome, ".ssh", "config");
        return new SshConfigVirtualSource(sshConfigPath);
    }

    /**
     * Loads all supported host entries from the configured file.
     */
    public List<SshConfigHost> load() throws IOException {
        if (!Files.exists(path)) {
            return List.of();
        }
        final String configText = Files.readString(path);
        return SshConfigParser.parse(configText);
    }
}
