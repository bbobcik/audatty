package cz.auderis.audatty.ssh;

import java.util.Objects;

/** A path in the endpoint's own namespace. */
public record SftpLocation(SftpEndpoint endpoint, String path) {
    public SftpLocation {
        Objects.requireNonNull(endpoint);
        Objects.requireNonNull(path);
    }
}
