package cz.auderis.audatty.ssh;

@FunctionalInterface
public interface SshShellSessionListener {

    void onEvent(SshShellSessionEvent event);
}
