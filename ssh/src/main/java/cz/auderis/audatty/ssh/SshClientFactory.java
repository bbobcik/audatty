package cz.auderis.audatty.ssh;

import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;

/**
 * Provides ssh client factory behavior for SSH transport code.
 */

@Slf4j
public final class SshClientFactory {

    /**
     * Creates the create client result.
     */
    public SshClient createClient() {
        log.trace("Creating Apache MINA SSH client");
        SshClient client = SshClient.setUpDefaultClient();
        log.debug("Apache MINA SSH client created class={}", client.getClass()
                                                                   .getName());
        return client;
    }
}
