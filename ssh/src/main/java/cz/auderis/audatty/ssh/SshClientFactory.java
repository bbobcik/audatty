package cz.auderis.audatty.ssh;

import lombok.extern.slf4j.Slf4j;
import org.apache.sshd.client.SshClient;

@Slf4j
public final class SshClientFactory {

    public SshClient createClient() {
        log.trace("Creating Apache MINA SSH client");
        SshClient client = SshClient.setUpDefaultClient();
        log.debug("Apache MINA SSH client created class={}", client.getClass().getName());
        return client;
    }
}
