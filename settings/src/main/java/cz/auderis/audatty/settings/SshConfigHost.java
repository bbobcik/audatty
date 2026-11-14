package cz.auderis.audatty.settings;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Read-only server definition discovered from an OpenSSH client configuration file.
 */
public record SshConfigHost(
        String pattern,
        String hostName,
        String user,
        int port,
        String identityFile,
        List<String> unsupportedDirectives,
        Set<String> explicitFields,
        SshConfigCompatibility.Resolution compatibility,
        boolean secondaryAlias
) {
    static boolean isLiteralAlias(String pattern) {
        return pattern.matches("[a-zA-Z0-9_.:-]+");
    }


    public SshConfigHost(String pattern, String hostName, String user, int port, String identityFile,
                         List<String> unsupportedDirectives, Set<String> explicitFields) {
        this(pattern, hostName, user, port, identityFile, unsupportedDirectives, explicitFields, false);
    }

    public SshConfigHost(String pattern, String hostName, String user, int port, String identityFile,
                         List<String> unsupportedDirectives, Set<String> explicitFields, boolean secondaryAlias) {
        this(pattern, hostName, user, port, identityFile, unsupportedDirectives, explicitFields, null, secondaryAlias);
    }

    public SshConfigHost(String pattern, String hostName, String user, int port, String identityFile,
                         List<String> unsupportedDirectives) {
        this(pattern, hostName, user, port, identityFile, unsupportedDirectives, Set.of());
    }

    public Optional<SshConfigCompatibility.Resolution> review() {
        return Optional.ofNullable(compatibility);
    }

    SshConfigHost withReview(SshConfigCompatibility.Resolution resolution) {
        return new SshConfigHost(pattern, hostName, user, port, identityFile, unsupportedDirectives, explicitFields,
                resolution, secondaryAlias);
    }

    public SshConfigHost {
        if (pattern == null || pattern.isBlank()) {
            throw new IllegalArgumentException("SSH config host pattern must be specified");
        }
        if (hostName == null || hostName.isBlank()) {
            hostName = pattern;
        }
        if (user == null) {
            user = "";
        }
        if (port <= 0 || port > 65_535) {
            port = 22;
        }
        if (identityFile == null) {
            identityFile = "";
        }
        unsupportedDirectives = unsupportedDirectives == null ? List.of() : List.copyOf(unsupportedDirectives);
        explicitFields = explicitFields == null ? Set.of() : Set.copyOf(explicitFields);
    }

    /**
     * Converts the read-only host entry to an Audatty profile shell for runtime use.
     */
    public SavedServerProfile toProfile(VirtualServerOverlay overlay) {
        VirtualServerOverlay effectiveOverlay = overlay == null ? VirtualServerOverlay.empty("ssh-config", pattern) : overlay;
        return new SavedServerProfile(
                "ssh-config:" + pattern,
                pattern,
                hostName,
                port,
                user,
                identityFile.isBlank() ? SavedServerAuthentication.PASSWORD : SavedServerAuthentication.PUBLIC_KEY,
                expandHome(identityFile),
                "",
                effectiveOverlay.presentationTitle(),
                effectiveOverlay.terminalPreferences(),
                effectiveOverlay.mcpAccessPreset(),
                effectiveOverlay.antiIdleSettings(),
                effectiveOverlay.keepaliveSettings(),
                effectiveOverlay.portForwardingRules());
    }

    private String expandHome(String value) {
        if (value == null || value.isBlank() || !value.startsWith("~/")) {
            return value == null ? "" : value;
        }
        final String userHome = System.getProperty("user.home");
        final String relativePath = value.substring(2);
        return Path.of(userHome, relativePath)
                   .toString();
    }
}
