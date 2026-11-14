package cz.auderis.audatty.ssh;

import java.util.List;

/**
 * Complete runtime parameters needed to open an SSH shell session.
 *
 * @param host                remote host
 * @param port                remote SSH port
 * @param username            SSH username
 * @param authentication      authentication method and material
 * @param antiIdlePolicy      optional shell anti-idle policy
 * @param keepalivePolicy     optional SSH transport keepalive policy
 * @param portForwardingRules enabled or disabled forwarding rules for the session
 */
public record SshConnectionParameters(
        String host,
        int port,
        String username,
        SshAuthentication authentication,
        SshAntiIdlePolicy antiIdlePolicy,
        SshKeepalivePolicy keepalivePolicy,
        List<SshPortForwardingRule> portForwardingRules,
        SshReviewedRoute reviewedRoute
) {

    public SshConnectionParameters(String host, int port, String username, SshAuthentication authentication,
                                   SshAntiIdlePolicy antiIdlePolicy, SshKeepalivePolicy keepalivePolicy,
                                   List<SshPortForwardingRule> portForwardingRules) {
        this(host, port, username, authentication, antiIdlePolicy, keepalivePolicy, portForwardingRules, null);
    }

    public SshConnectionParameters withReviewedRoute(SshReviewedRoute route) {
        return new SshConnectionParameters(host, port, username, authentication, antiIdlePolicy, keepalivePolicy,
                portForwardingRules, route);
    }

    public SshConnectionParameters(
            String host,
            int port,
            String username,
            SshAuthentication authentication,
            SshAntiIdlePolicy antiIdlePolicy
    ) {
        this(host, port, username, authentication, antiIdlePolicy, null, null);
    }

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
        if (reviewedRoute != null && (!reviewedRoute.destination().host().equalsIgnoreCase(host)
                || reviewedRoute.destination().port() != port || !reviewedRoute.destination().account().equals(username)
                || reviewedRoute.destination().authentication() != authentication)) {
            throw new IllegalArgumentException("The reviewed route does not match the destination or selected authentication");
        }
        if (antiIdlePolicy == null) {
            antiIdlePolicy = SshAntiIdlePolicy.disabled();
        }
        if (keepalivePolicy == null) {
            keepalivePolicy = SshKeepalivePolicy.disabled();
        }
        if (portForwardingRules == null) {
            portForwardingRules = List.of();
        } else {
            portForwardingRules = List.copyOf(portForwardingRules);
        }
    }

    public SshConnectionParameters(
            String host,
            int port,
            String username,
            SshAuthentication authentication,
            SshAntiIdlePolicy antiIdlePolicy,
            SshKeepalivePolicy keepalivePolicy
    ) {
        this(host, port, username, authentication, antiIdlePolicy, keepalivePolicy, null);
    }

    public SshConnectionParameters(String host, int port, String username, SshAuthentication authentication) {
        this(host, port, username, authentication, null, null, null);
    }
}
