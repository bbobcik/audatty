package cz.auderis.audatty.app.semantic;

/**
 * Carries session identity data across semantic session boundaries.
 */

public record SessionIdentity(
        String sessionId,
        String savedServerId,
        String title,
        String remoteHost,
        int remotePort,
        String username) {

    public SessionIdentity {
        sessionId = normalize(sessionId);
        savedServerId = normalize(savedServerId);
        title = normalize(title);
        remoteHost = normalize(remoteHost);
        username = normalize(username);
        if (remotePort < 0) {
            throw new IllegalArgumentException("Remote port must not be negative");
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value;
    }

}
