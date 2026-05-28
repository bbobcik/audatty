package cz.auderis.audatty.ssh.hostkey;

@FunctionalInterface
public interface HostKeyPrompt {

    HostKeyDecision decide(HostKeyIdentity identity);
}
