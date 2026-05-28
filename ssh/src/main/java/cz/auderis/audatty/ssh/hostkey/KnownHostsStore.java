package cz.auderis.audatty.ssh.hostkey;

import java.io.IOException;
import java.util.Optional;

public interface KnownHostsStore {

    Optional<HostKeyIdentity> find(String host, int port) throws IOException;

    void store(HostKeyIdentity identity) throws IOException;
}
