package cz.auderis.audatty.ssh;

import java.util.Objects;

/** Filesystem and authentication identity for a file operation. */
public sealed interface SftpEndpoint permits SftpEndpoint.Local, SftpEndpoint.Remote {
    record Local() implements SftpEndpoint {}

    record Remote(SshConnectionParameters parameters) implements SftpEndpoint {
        public Remote {
            Objects.requireNonNull(parameters);
        }
    }
}
