package cz.auderis.audatty.settings;

import java.io.IOException;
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
        String text;
        try {
            text = SshConfigIncludes.read(path);
        } catch (NoSuchFileException missing) {
            return new Snapshot(false, SshConfigParser.inspect(""));
        }
        var legacy = SshConfigParser.inspect(text);
        String localUser = System.getProperty("user.name");
        Path userHome = Path.of(System.getProperty("user.home"));
        var includes = new SshConfigIncludes(path.toAbsolutePath().getParent(), userHome);
        var files = includes.snapshot(text, path);
        var hosts = legacy.hosts().stream().map(host -> review(host, localUser, files)).toList();
        return new Snapshot(true, new SshConfigParser.Inspection(hosts, legacy.outOfScope()));
    }

    private static SshConfigHost review(SshConfigHost host, String localUser, List<SshConfigReview.Entry> files) {
        if (!SshConfigHost.isLiteralAlias(host.pattern())) {
            return host;
        }
        var resolver = new SshConfigReview(host.pattern(), localUser);
        resolver.apply(files);
        return host.withReview(resolver.result(host));
    }

    public record Snapshot(boolean present, SshConfigParser.Inspection configuration) { }
}
