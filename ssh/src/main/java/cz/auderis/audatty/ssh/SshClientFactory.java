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
