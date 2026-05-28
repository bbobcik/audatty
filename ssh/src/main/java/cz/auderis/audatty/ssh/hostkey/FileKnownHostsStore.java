package cz.auderis.audatty.ssh.hostkey;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Optional;

public final class FileKnownHostsStore implements KnownHostsStore {

    private final Path path;

    public FileKnownHostsStore(Path path) {
        this.path = path;
    }

    @Override
    public Optional<HostKeyIdentity> find(String host, int port) throws IOException {
        if (!Files.exists(path)) {
            return Optional.empty();
        }
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            Optional<HostKeyIdentity> identity = parseLine(line);
            if (identity.isPresent() && identity.orElseThrow().host().equals(host) && identity.orElseThrow().port() == port) {
                return identity;
            }
        }
        return Optional.empty();
    }

    @Override
    public void store(HostKeyIdentity identity) throws IOException {
        Files.createDirectories(path.getParent());
        String line = String.join(" ", identity.hostAndPort(), identity.algorithm(), identity.encodedKey()) + System.lineSeparator();
        Files.writeString(path, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private Optional<HostKeyIdentity> parseLine(String line) {
        if (line.isBlank() || line.startsWith("#")) {
            return Optional.empty();
        }
        List<String> parts = List.of(line.trim().split("\\s+"));
        if (parts.size() != 3) {
            return Optional.empty();
        }
        String[] hostPort = parts.getFirst().split(":", 2);
        if (hostPort.length != 2) {
            return Optional.empty();
        }
        try {
            return Optional.of(new HostKeyIdentity(hostPort[0], Integer.parseInt(hostPort[1]), parts.get(1), parts.get(2)));
        } catch (IllegalArgumentException exception) {
            return Optional.empty();
        }
    }
}
