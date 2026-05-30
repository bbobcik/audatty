package cz.auderis.audatty.ssh.hostkey;

/**
 * Defines the contract for host key prompt integrations in host-key verification code.
 */

@FunctionalInterface
public interface HostKeyPrompt {

    HostKeyDecision decide(HostKeyIdentity identity);
}
