package cz.auderis.audatty.ssh;

/**
 * Defines the contract for ssh shell session listener integrations in SSH transport code.
 */

@FunctionalInterface
public interface SshShellSessionListener {

    void onEvent(SshShellSessionEvent event);
}
