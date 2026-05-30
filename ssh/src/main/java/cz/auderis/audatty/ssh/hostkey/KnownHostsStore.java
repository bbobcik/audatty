package cz.auderis.audatty.ssh.hostkey;

import java.io.IOException;
import java.util.Optional;

/**
 * Defines the contract for known hosts store integrations in host-key verification code.
 */

public interface KnownHostsStore {

    Optional<HostKeyIdentity> find(String host, int port) throws IOException;

    void store(HostKeyIdentity identity) throws IOException;
}
