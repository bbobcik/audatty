package cz.auderis.audatty.ssh;

import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.ClientBuilder;
import org.apache.sshd.client.SshClient;
import org.apache.sshd.client.config.hosts.HostConfigEntryResolver;

/**
 * Provides ssh client factory behavior for SSH transport code.
 */

@Slf4j
public class SshClientFactory {

    /**
     * Creates the create client result.
     */
    public SshClient createClient() {
        log.trace("Creating Apache MINA SSH client");
        SshClient client = SshClient.setUpDefaultClient();
        client.setServiceFactories(java.util.List.of(
                org.apache.sshd.client.session.ClientUserAuthServiceFactory.INSTANCE,
                new SshForwardingMetrics.ConnectionFactory()));
        client.setChannelStreamWriterResolver(SshForwardingMetrics::writer);
        client.setForwardingFilter(new org.apache.sshd.server.forward.RejectAllForwardingFilter() {
            @Override public boolean canConnect(org.apache.sshd.server.forward.TcpForwardingFilter.Type type,
                                                org.apache.sshd.common.util.net.SshdSocketAddress address,
                                                org.apache.sshd.common.session.Session session) {
                return type == org.apache.sshd.server.forward.TcpForwardingFilter.Type.Forwarded
                        && SshForwardingMetrics.allowsRemoteTarget(session, address);
            }
        });
        client.setHostConfigEntryResolver(hostConfigResolver());
        log.debug("Apache MINA SSH client created class={}", client.getClass()
                                                                   .getName());
        return client;
    }

    /** Supplies the resolver used by the client's initial, reviewed configuration lookup. */
    protected HostConfigEntryResolver hostConfigResolver() {
        return ClientBuilder.DEFAULT_HOST_CONFIG_ENTRY_RESOLVER;
    }
}
