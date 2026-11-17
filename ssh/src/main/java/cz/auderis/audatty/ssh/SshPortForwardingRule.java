package cz.auderis.audatty.ssh;

/**
 * Runtime SSH port-forwarding rule.
 *
 * @param name       display name used in diagnostics
 * @param kind       forwarding kind
 * @param enabled    whether the rule should be started
 * @param bindHost   local or remote bind host
 * @param bindPort   local or remote bind port
 * @param targetHost target host for local or remote forwarding
 * @param targetPort target port for local or remote forwarding
 * @param startupFailurePolicy action if this rule cannot start with the SSH session
 */
public record SshPortForwardingRule(
        String name,
        SshPortForwardingKind kind,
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

    public SshPortForwardingRule(String name, SshPortForwardingKind kind, boolean enabled,
                                 String bindHost, int bindPort, String targetHost, int targetPort) {
        this(name, kind, enabled, bindHost, bindPort, targetHost, targetPort, StartupFailurePolicy.CONTINUE_WITH_WARNING);
    }

    public SshPortForwardingRule {
        java.util.Objects.requireNonNull(startupFailurePolicy);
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
        if (kind == SshPortForwardingKind.DYNAMIC) {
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
