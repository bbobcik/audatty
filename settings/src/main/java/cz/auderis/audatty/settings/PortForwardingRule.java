package cz.auderis.audatty.settings;

import java.util.UUID;

/**
 * Saved-server SSH port-forwarding rule.
 *
 * @param id         stable rule identifier
 * @param name       display name
 * @param kind       forwarding kind
 * @param enabled    whether the rule starts when a session opens
 * @param bindHost   local or remote bind host
 * @param bindPort   local or remote bind port
 * @param targetHost target host for local or remote forwarding
 * @param targetPort target port for local or remote forwarding
 * @param startupFailurePolicy action if forwarding cannot start with the SSH session
 */
public record PortForwardingRule(
        String id,
        String name,
        PortForwardingKind kind,
        boolean enabled,
        String bindHost,
        int bindPort,
        String targetHost,
        int targetPort,
        StartupFailurePolicy startupFailurePolicy
) {
    public enum StartupFailurePolicy {
        CONTINUE_WITH_WARNING, CONTINUE_SILENTLY, REUSE_EXISTING, ABORT_CONNECTION
    }

    public PortForwardingRule(String id, String name, PortForwardingKind kind, boolean enabled,
                              String bindHost, int bindPort, String targetHost, int targetPort) {
        this(id, name, kind, enabled, bindHost, bindPort, targetHost, targetPort, StartupFailurePolicy.CONTINUE_WITH_WARNING);
    }

    public PortForwardingRule {
        if (startupFailurePolicy == null) {
            startupFailurePolicy = StartupFailurePolicy.CONTINUE_WITH_WARNING;
        }
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID()
                     .toString();
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Port forwarding rule name must be specified");
        }
        if (kind == null) {
            throw new IllegalArgumentException("Port forwarding rule kind must be specified");
        }
        if (bindHost == null || bindHost.isBlank()) {
            bindHost = "127.0.0.1";
        }
        validatePort("bind", bindPort);
        if (kind == PortForwardingKind.DYNAMIC) {
            targetHost = "";
            targetPort = 0;
        } else {
            if (targetHost == null || targetHost.isBlank()) {
                throw new IllegalArgumentException("Port forwarding target host must be specified");
            }
            validatePort("target", targetPort);
        }
    }

    private static void validatePort(String label, int port) {
        if (port <= 0 || port > 65_535) {
            throw new IllegalArgumentException("Port forwarding " + label + " port must be between 1 and 65535");
        }
    }

}
