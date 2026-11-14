package cz.auderis.audatty.ssh;

import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult;

import java.net.SocketAddress;
import java.util.Objects;
import java.util.List;
import java.util.UUID;

/** Identity and peer verification evidence for one authenticated direct SSH attempt. */
public record SshConnectionBinding(
        UUID attemptId,
        SshSessionAuthentication.Purpose purpose,
        String host,
        int port,
        String account,
        SocketAddress directPeer,
        HostKeyVerificationResult hostKey,
        List<Hop> verifiedPath,
        String routeName
) {
    public SshConnectionBinding(UUID attemptId, SshSessionAuthentication.Purpose purpose, String host, int port,
                                String account, SocketAddress directPeer, HostKeyVerificationResult hostKey) {
        this(attemptId, purpose, host, port, account, directPeer, hostKey, List.of(Hop.verified(host, port, account, hostKey)), "");
    }

    public SshConnectionBinding {
        verifiedPath = List.copyOf(verifiedPath);
        routeName = Objects.requireNonNull(routeName);
        Objects.requireNonNull(attemptId);
        Objects.requireNonNull(purpose);
        Objects.requireNonNull(host);
        Objects.requireNonNull(account);
        Objects.requireNonNull(directPeer);
        if (!Objects.requireNonNull(hostKey).accepted()) {
            throw new IllegalArgumentException("A connection binding requires an accepted host key");
        }
    }

    /** Safe path evidence in route order. No authentication objects or credentials are retained. */
    public record Hop(String host, int port, String account, String hostKeyFingerprint) {
        static Hop verified(String host, int port, String account, HostKeyVerificationResult hostKey) {
            return new Hop(host, port, account, hostKey.identity().keyDetails().fingerprint());
        }
    }
}
