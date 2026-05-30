package cz.auderis.audatty.ssh.hostkey;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Optional;

/**
 * Provides file known hosts store behavior for host-key verification code.
 */

@Slf4j
public final class FileKnownHostsStore implements KnownHostsStore {

    private final Path path;

    public FileKnownHostsStore(Path path) {
        this.path = path;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Optional<HostKeyIdentity> find(String host, int port) throws IOException {
        log.trace("Looking up SSH known-host key host={} port={} path={}", host, port, path);
        if (!Files.exists(path)) {
            log.debug("SSH known-hosts file is not present path={}", path);
            return Optional.empty();
        }
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            Optional<HostKeyIdentity> identity = parseLine(line);
            if (identity.isPresent() && identity.orElseThrow()
                                                .host()
                                                .equals(host) && identity.orElseThrow()
                                                                         .port() == port) {
                log.debug("SSH known-host key found host={} port={} algorithm={}", host, port, identity.orElseThrow()
                                                                                                       .algorithm());
                return identity;
            }
        }
        log.debug("SSH known-host key not found host={} port={}", host, port);
        return Optional.empty();
    }

    private Optional<HostKeyIdentity> parseLine(String line) {
        if (line.isBlank() || line.startsWith("#")) {
            return Optional.empty();
        }
        List<String> parts = List.of(line.trim()
                                         .split("\\s+"));
        if (parts.size() != 3) {
            log.warn("Ignoring malformed SSH known-hosts line: expected 3 fields");
            return Optional.empty();
        }
        String[] hostPort = parts.getFirst()
                                 .split(":", 2);
        if (hostPort.length != 2) {
            log.warn("Ignoring malformed SSH known-hosts line: missing host:port");
            return Optional.empty();
        }
        try {
            final int port = Integer.parseInt(hostPort[1]);
            final HostKeyIdentity identity = new HostKeyIdentity(hostPort[0], port, parts.get(1), parts.get(2));
            return Optional.of(identity);
        } catch (IllegalArgumentException exception) {
            log.warn("Ignoring malformed SSH known-hosts line hostAndPort={}", parts.getFirst(), exception);
            return Optional.empty();
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void store(HostKeyIdentity identity) throws IOException {
        log.info("Storing SSH known-host key host={} algorithm={} path={}", identity.hostAndPort(), identity.algorithm(), path);
        Files.createDirectories(path.getParent());
        String line = String.join(" ", identity.hostAndPort(), identity.algorithm(), identity.encodedKey()) + System.lineSeparator();
        Files.writeString(path, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
