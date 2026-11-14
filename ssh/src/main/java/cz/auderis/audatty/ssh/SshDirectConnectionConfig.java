package cz.auderis.audatty.ssh;

import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.config.hosts.HostConfigEntry;
import org.apache.sshd.common.util.net.SshdSocketAddress;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/** Checks MINA's implicit OpenSSH lookup against the parameters Audatty presented for review. */
final class SshDirectConnectionConfig {
    private SshDirectConnectionConfig() {
    }

    static HostConfigEntry resolve(SshClient client, SshConnectionParameters parameters) throws IOException {
        String host = parameters.host();
        int port = parameters.port();
        String account = parameters.username();
        var resolver = client.getHostConfigEntryResolver();
        HostConfigEntry entry = resolver == null ? null : resolver.resolveEffectiveHost(host, port, null, account, null, null);
        if (entry != null) {
            verifyReviewedSettings(entry, parameters);
        }
        // The selected key is loaded once by the authentication boundary.
        return new HostConfigEntry(SshdSocketAddress.isIPv6Address(host) ? "" : host, host, port, account, null);
    }

    private static void verifyReviewedSettings(HostConfigEntry entry, SshConnectionParameters parameters) throws IOException {
        String host = parameters.host();
        boolean sameHost = host.indexOf(':') >= 0 ? host.equals(entry.getHostName()) : host.equalsIgnoreCase(entry.getHostName());
        if (!sameHost || parameters.port() != entry.getPort() || !parameters.username().equals(entry.getUsername())) {
            throw unsupported("the reviewed host, port, or account");
        }
        if (overrides(entry.getProxyJump()) || overrides(entry.getProperty("ProxyCommand"))) {
            throw unsupported("the reviewed direct route");
        }
        if (overrides(entry.getProperty(HostConfigEntry.IDENTITY_AGENT))
                || hasAdditionalCertificate(entry, parameters.authentication())
                || hasAdditionalIdentity(entry, parameters.authentication())) {
            throw unsupported("the reviewed authentication settings");
        }
    }

    private static boolean overrides(String value) {
        return value != null && !value.isBlank() && !"none".equalsIgnoreCase(value);
    }

    private static boolean hasAdditionalIdentity(HostConfigEntry entry, SshAuthentication authentication) {
        var identities = entry.getIdentities();
        if (identities.isEmpty()) {
            return false;
        }
        if (identities.size() != 1 || !(authentication instanceof SshAuthentication.PublicKeyFile(var selectedKey, _, _))) {
            return true;
        }
        return !matchesPath(selectedKey, identities.iterator().next());
    }

    private static boolean hasAdditionalCertificate(HostConfigEntry entry, SshAuthentication authentication) {
        String certificate = entry.getProperty(HostConfigEntry.CERTIFICATE_FILE_CONFIG_PROP);
        return overrides(certificate) && (!(authentication instanceof SshAuthentication.PublicKeyFile(_, _, var selected))
                || selected == null || !matchesPath(selected, certificate));
    }

    private static boolean matchesPath(Path selected, String configured) {
        try {
            return selected.toAbsolutePath().normalize().equals(Path.of(configured).toAbsolutePath().normalize());
        } catch (InvalidPathException invalid) {
            return false;
        }
    }

    private static IOException unsupported(String difference) {
        return new IOException("OpenSSH configuration would change " + difference + ". Audatty supports only reviewed direct SSH connections.");
    }
}
