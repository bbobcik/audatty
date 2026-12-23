package cz.auderis.audatty.ssh;

/** Identifies the operation for which an SSH connection is authenticated. */
public enum SshConnectionPurpose {
    SHELL, SFTP, PROBE, KEY_VERIFICATION, FORWARDING, SAFETY_NET
}
