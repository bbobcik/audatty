package cz.auderis.audatty.ssh.hostkey;

import java.io.IOException;
import java.util.Optional;

/**
 * Defines the contract for known hosts store integrations in host-key verification code.
 */

public interface KnownHostsStore {

    Optional<HostKeyIdentity> find(String host, int port) throws IOException;

    /** Adds an absent pin or confirms a matching pin. Throws when the address already has a different pin. */
    void store(HostKeyIdentity identity) throws IOException;
}
