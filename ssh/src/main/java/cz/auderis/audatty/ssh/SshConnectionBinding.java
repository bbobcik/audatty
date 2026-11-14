package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult;

import java.net.SocketAddress;
import java.util.Objects;
import java.util.UUID;

/** Identity and peer verification evidence for one authenticated direct SSH attempt. */
public record SshConnectionBinding(
        UUID attemptId,
        SshSessionAuthentication.Purpose purpose,
        String host,
        int port,
        String account,
        SocketAddress directPeer,
        HostKeyVerificationResult hostKey
) {
    public SshConnectionBinding {
        Objects.requireNonNull(attemptId);
        Objects.requireNonNull(purpose);
        Objects.requireNonNull(host);
        Objects.requireNonNull(account);
        Objects.requireNonNull(directPeer);
        if (!Objects.requireNonNull(hostKey).accepted()) {
            throw new IllegalArgumentException("A connection binding requires an accepted host key");
        }
    }
}
