package cz.auderis.audatty.ssh;

import java.util.Map;

/**
 * Terminal identity deliberately advertised to the remote SSH shell.
 *
 * @param term        terminal type used for the allocated PTY
 * @param environment additional environment variables requested for the shell channel
 */
public record SshTerminalIdentity(String term, Map<String, String> environment) {

    public static final String DEFAULT_TERM = "xterm-256color";

    public SshTerminalIdentity {
        if (term == null || term.isBlank()) {
            throw new IllegalArgumentException("SSH terminal TERM must be specified");
        }
        environment = environment == null ? Map.of() : Map.copyOf(environment);
    }

    /**
     * Handles the conservative default operation.
     */
    public static SshTerminalIdentity conservativeDefault() {
        return new SshTerminalIdentity(DEFAULT_TERM, Map.of());
    }

}
