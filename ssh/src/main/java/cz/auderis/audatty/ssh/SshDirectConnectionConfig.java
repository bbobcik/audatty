package cz.auderis.audatty.ssh;

import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.config.hosts.HostConfigEntry;
import org.apache.sshd.common.util.net.SshdSocketAddress;

import java.io.IOException;

import static cz.auderis.audatty.ssh.SshConnectionConfigurationException.Reason.OPENSSH_ENDPOINT_RULE;
import static cz.auderis.audatty.ssh.SshConnectionConfigurationException.Reason.OPENSSH_PROXY_RULE;

/** Checks the requested endpoint and route, then supplies an explicit MINA transport configuration. */
@Slf4j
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
            verifyReviewedRoute(entry, parameters);
        }
        // Authentication loads only the selected profile credential, independently of this lookup.
        return new HostConfigEntry(SshdSocketAddress.isIPv6Address(host) ? "" : host, host, port, account, null);
    }

    private static void verifyReviewedRoute(HostConfigEntry entry, SshConnectionParameters parameters) throws IOException {
        String host = parameters.host();
        boolean sameHost = host.indexOf(':') >= 0 ? host.equals(entry.getHostName()) : host.equalsIgnoreCase(entry.getHostName());
        if (!sameHost || parameters.port() != entry.getPort() || !parameters.username().equals(entry.getUsername())) {
            throw rejected(OPENSSH_ENDPOINT_RULE);
        }
        if (overrides(entry.getProxyJump()) || overrides(entry.getProperty("ProxyCommand"))) {
            throw rejected(OPENSSH_PROXY_RULE);
        }
    }

    private static boolean overrides(String value) {
        return value != null && !value.isBlank() && !"none".equalsIgnoreCase(value);
    }

    private static SshConnectionConfigurationException rejected(SshConnectionConfigurationException.Reason reason) {
        var failure = new SshConnectionConfigurationException(reason);
        log.warn("SSH connection stopped before login reason={}. {}", failure.reason(), failure.getMessage());
        return failure;
    }
}
