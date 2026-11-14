package cz.auderis.audatty.ssh.hostkey;

import java.net.Inet6Address;
import java.util.Locale;

/** Canonical identity of an SSH destination independent of its host key. */
record HostKeyAddress(String host, int port) {

    HostKeyAddress {
        if (host == null || host.isBlank() || host.startsWith("#")
                || host.codePoints().anyMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c))) {
            throw new IllegalArgumentException("Invalid SSH host");
        }
        if (port <= 0 || port > 65_535) {
            throw new IllegalArgumentException("Port must be between 1 and 65535");
        }
        if (host.startsWith("[") && host.endsWith("]") && host.contains(":")) {
            host = host.substring(1, host.length() - 1);
        }
        if (host.indexOf('[') >= 0 || host.indexOf(']') >= 0) {
            throw new IllegalArgumentException("Invalid SSH host brackets");
        }
        host = host.indexOf(':') >= 0 ? canonicalIpv6(host) : host.toLowerCase(Locale.ROOT);
    }

    private static String canonicalIpv6(String host) {
        // A scope name identifies a local interface. Preserve it without resolving it on this machine.
        int scopeStart = host.indexOf('%');
        String literal = scopeStart < 0 ? host : host.substring(0, scopeStart);
        String scope = scopeStart < 0 ? "" : host.substring(scopeStart);
        if (scope.equals("%") || scope.indexOf('%', 1) >= 0) {
            throw new IllegalArgumentException("Invalid IPv6 scope");
        }
        var address = Inet6Address.ofLiteral(literal);
        if (address instanceof Inet6Address) {
            return address.getHostAddress() + scope;
        }
        // Java returns Inet4Address for mapped literals. Keep them distinct from IPv4 destinations.
        return "::ffff:" + address.getHostAddress() + scope;
    }

    static HostKeyAddress parseStored(String address) {
        // Legacy IPv6 rows have no brackets and use the final colon as the port separator.
        int separator = address.lastIndexOf(':');
        if (separator < 0) {
            throw new IllegalArgumentException("Missing SSH port");
        }
        return new HostKeyAddress(address.substring(0, separator), Integer.parseInt(address.substring(separator + 1)));
    }

    @Override
    public String toString() {
        return host.indexOf(':') >= 0 ? "[" + host + "]:" + port : host + ":" + port;
    }
}
