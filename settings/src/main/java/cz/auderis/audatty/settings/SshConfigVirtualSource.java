package cz.auderis.audatty.settings;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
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
        return inspect().configuration().hosts();
    }

    /** Reads the startup snapshot. An unavailable file never supplies cached hosts. */
    public Snapshot inspect() throws IOException {
        try {
            return new Snapshot(true, SshConfigParser.inspect(Files.readString(path)));
        } catch (NoSuchFileException missing) {
            return new Snapshot(false, SshConfigParser.inspect(""));
        }
    }

    public record Snapshot(boolean present, SshConfigParser.Inspection configuration) { }
}
