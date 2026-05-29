package cz.auderis.audatty.ssh;

/**
 * Complete runtime parameters needed to open an SSH shell session.
 *
 * @param host remote host
 * @param port remote SSH port
 * @param username SSH username
 * @param authentication authentication method and material
 * @param antiIdlePolicy optional shell anti-idle policy
 * @param keepalivePolicy optional SSH transport keepalive policy
 */
public record SshConnectionParameters(
        String host,
        int port,
        String username,
        SshAuthentication authentication,
        SshAntiIdlePolicy antiIdlePolicy,
        SshKeepalivePolicy keepalivePolicy
) {

    public SshConnectionParameters {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("SSH host must be specified");
        }
        if (port <= 0 || port > 65_535) {
            throw new IllegalArgumentException("SSH port must be between 1 and 65535");
        }
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("SSH username must be specified");
        }
        if (authentication == null) {
            throw new IllegalArgumentException("SSH authentication must be specified");
        }
        if (antiIdlePolicy == null) {
            antiIdlePolicy = SshAntiIdlePolicy.disabled();
        }
        if (keepalivePolicy == null) {
            keepalivePolicy = SshKeepalivePolicy.disabled();
        }
    }

    public SshConnectionParameters(
            String host,
            int port,
            String username,
            SshAuthentication authentication,
            SshAntiIdlePolicy antiIdlePolicy
    ) {
        this(host, port, username, authentication, antiIdlePolicy, null);
    }

    public SshConnectionParameters(String host, int port, String username, SshAuthentication authentication) {
        this(host, port, username, authentication, null, null);
    }
}
