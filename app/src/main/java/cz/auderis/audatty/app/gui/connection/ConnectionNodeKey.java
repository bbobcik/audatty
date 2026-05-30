package cz.auderis.audatty.app.gui.connection;

import java.util.Objects;

/**
 * Stable logical key for a connection manager tree node.
 */
public record ConnectionNodeKey(
        ConnectionNodeKind kind,
        String sourceId,
        String nodeId
) {

    private static final String APPLICATION_EXTERNAL_FORM = "application";

    public ConnectionNodeKey {
        kind = Objects.requireNonNull(kind, "kind");
        sourceId = normalized(sourceId);
        nodeId = normalized(nodeId);
        if (kind != ConnectionNodeKind.APPLICATION && nodeId.isBlank()) {
            throw new IllegalArgumentException("Connection node key id must be specified for " + kind);
        }
    }

    /**
     * Returns the singleton application node key.
     */
    public static ConnectionNodeKey application() {
        return new ConnectionNodeKey(ConnectionNodeKind.APPLICATION, "", "");
    }

    /**
     * Returns a group node key.
     */
    public static ConnectionNodeKey group(String sourceId, String groupId) {
        return new ConnectionNodeKey(ConnectionNodeKind.GROUP, sourceId, groupId);
    }

    /**
     * Returns a server node key.
     */
    public static ConnectionNodeKey server(String sourceId, String serverId) {
        return new ConnectionNodeKey(ConnectionNodeKind.SERVER, sourceId, serverId);
    }

    /**
     * Returns a runtime session node key.
     */
    public static ConnectionNodeKey session(String sessionId) {
        return new ConnectionNodeKey(ConnectionNodeKind.SESSION, "", sessionId);
    }

    /**
     * Parses a persisted connection node key.
     */
    public static ConnectionNodeKey parse(String externalForm) {
        String value = normalized(externalForm);
        if (value.isBlank() || APPLICATION_EXTERNAL_FORM.equals(value)) {
            return application();
        }
        String[] parts = value.split(":", 3);
        if (parts.length < 2) {
            throw new IllegalArgumentException("Invalid connection node key: " + externalForm);
        }
        return switch (parts[0]) {
            case "group" -> parts.length == 3 ? group(parts[1], parts[2]) : invalid(externalForm);
            case "server" -> parts.length == 3 ? server(parts[1], parts[2]) : invalid(externalForm);
            case "session" -> session(parts[1]);
            default -> throw new IllegalArgumentException("Invalid connection node key: " + externalForm);
        };
    }

    /**
     * Returns a stable string suitable for persisted settings.
     */
    public String externalForm() {
        return switch (kind) {
            case APPLICATION -> APPLICATION_EXTERNAL_FORM;
            case GROUP -> "group:" + sourceId + ":" + nodeId;
            case SERVER -> "server:" + sourceId + ":" + nodeId;
            case SESSION -> "session:" + nodeId;
        };
    }

    /**
     * Returns true when the key identifies runtime-only state.
     */
    public boolean runtimeOnly() {
        return kind == ConnectionNodeKind.SESSION;
    }

    @Override
    public String toString() {
        return externalForm();
    }

    private static ConnectionNodeKey invalid(String externalForm) {
        throw new IllegalArgumentException("Invalid connection node key: " + externalForm);
    }

    private static String normalized(String value) {
        return value == null ? "" : value.trim();
    }
}
