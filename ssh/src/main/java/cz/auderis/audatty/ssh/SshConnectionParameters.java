package cz.auderis.audatty.ssh;

public record SshConnectionParameters(String host, int port, String username, SshAuthentication authentication) {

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
    }
}
