package cz.auderis.audatty.ssh;

import org.apache.sshd.client.SshClient;

public final class SshClientFactory {

    public SshClient createClient() {
        return SshClient.setUpDefaultClient();
    }
}
