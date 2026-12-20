package cz.auderis.audatty.ssh;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.net.Inet6Address;
import java.util.function.BooleanSupplier;

/** An ordered, explicitly reviewed SSH route. Credentials are scoped to one target per attempt. */
public record SshReviewedRoute(String name, List<Hop> bastions, Hop destination, BooleanSupplier stillApproved) {
    private static final int MAX_BASTIONS = 4;

    public SshReviewedRoute {
        if (name == null || name.isBlank() || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Route name must be specified");
        }
        bastions = List.copyOf(bastions);
        Objects.requireNonNull(destination);
        Objects.requireNonNull(stillApproved);
        if (bastions.size() > MAX_BASTIONS) {
            throw new IllegalArgumentException("At most four bastions are supported");
        }
        var endpoints = new HashSet<String>();
        for (Hop hop : bastions) {
            if (!endpoints.add(hop.endpointKey())) {
                throw new IllegalArgumentException("Bastion route repeats a network endpoint");
            }
        }
        if (!endpoints.add(destination.endpointKey())) {
            throw new IllegalArgumentException("Destination is already in the bastion route");
        }
    }

    public record Hop(String host, int port, String account, String verifiedHostFingerprint, SshAuthentication authentication) {
        public Hop {
            if (host == null || host.isBlank() || account == null || account.isBlank()
                    || host.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.isWhitespace(c))
                    || account.codePoints().anyMatch(c -> Character.isISOControl(c) || Character.isWhitespace(c))
                    || host.indexOf('[') >= 0 || host.indexOf(']') >= 0
                    || port < 1 || port > 65535) {
                throw new IllegalArgumentException("Specify the SSH host, port and account for each hop");
            }
            if (verifiedHostFingerprint == null || !verifiedHostFingerprint.matches("SHA256:[A-Za-z0-9+/]{43}")) {
                throw new IllegalArgumentException("Each reviewed endpoint requires a SHA-256 host-key fingerprint");
            }
            Objects.requireNonNull(authentication);
        }

        private String endpointKey() {
            String normalized = host.toLowerCase(Locale.ROOT);
            if (host.indexOf(':') >= 0) {
                int scope = host.indexOf('%');
                if (scope >= 0) {
                    normalized = Inet6Address.ofLiteral(host.substring(0, scope)).getHostAddress() + host.substring(scope);
                } else {
                    normalized = Inet6Address.ofLiteral(host).getHostAddress();
                }
            } else if (normalized.endsWith(".")) {
                normalized = normalized.substring(0, normalized.length() - 1);
            }
            return normalized + "\0" + port;
        }

        SshConnectionParameters connectionParameters(SshKeepalivePolicy keepalive) {
            return new SshConnectionParameters(host, port, account, authentication, null, keepalive);
        }

        @Override
        public String toString() {
            return account + "@" + (host.contains(":") ? "[" + host + "]" : host) + ":" + port
                    + " (" + verifiedHostFingerprint + ")";
        }
    }

    @Override
    public String toString() {
        var path = new java.util.ArrayList<>(bastions);
        path.add(destination);
        return name + " " + String.join(" → ", path.stream().map(Hop::toString).toList());
    }
}
