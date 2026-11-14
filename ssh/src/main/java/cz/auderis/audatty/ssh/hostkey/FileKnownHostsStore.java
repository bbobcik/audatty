package cz.auderis.audatty.ssh.hostkey;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Reads and atomically adds pins to the Audatty profile's known_hosts file. */
public final class FileKnownHostsStore implements KnownHostsStore {

    // FileChannel locks arbitrate across processes. Serialize JVM writers so their locks cannot overlap.
    private static final Object WRITE_MONITOR = new Object();

    private final Path path;

    public FileKnownHostsStore(Path path) {
        this.path = path.toAbsolutePath().normalize();
    }

    @Override
    public Optional<HostKeyIdentity> find(String host, int port) throws IOException {
        return Optional.ofNullable(read().pins().get(new HostKeyAddress(host, port)));
    }

    @Override
    public List<HostKeyIdentity> list() throws IOException {
        return read().pins().values().stream().sorted(Comparator.comparing(HostKeyIdentity::host)
                .thenComparingInt(HostKeyIdentity::port)).toList();
    }

    @Override
    public void store(HostKeyIdentity identity) throws IOException {
        synchronized (WRITE_MONITOR) {
            Files.createDirectories(path.getParent());
            Path lockPath = path.resolveSibling(path.getFileName() + ".lock");
            try (var channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                 var _ = channel.lock()) {
                insert(identity);
            }
        }
    }

    private void insert(HostKeyIdentity identity) throws IOException {
        Snapshot snapshot = read();
        HostKeyIdentity saved = snapshot.pins().get(identity.address());
        if (saved != null) {
            if (!saved.sameKey(identity)) {
                throw new IOException("A different SSH host key is already pinned for " + identity.hostAndPort());
            }
            return;
        }

        String original = snapshot.contents();
        String separator = original.isEmpty() || original.endsWith("\n") || original.endsWith("\r") ? "" : System.lineSeparator();
        String row = String.join(" ", identity.hostAndPort(), identity.algorithm(), identity.encodedKey());
        Path staging = Files.createTempFile(path.getParent(), ".audatty-known-hosts-", ".tmp");
        try {
            Files.writeString(staging, original + separator + row + System.lineSeparator());
            Files.move(staging, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(staging);
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
    }

    private Snapshot read() throws IOException {
        try {
            if (!Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isRegularFile()) {
                throw new IOException("SSH known-hosts path is not a regular file");
            }
        } catch (NoSuchFileException missing) {
            return new Snapshot("", Map.of());
        }

        String contents = Files.readString(path);
        Map<HostKeyAddress, HostKeyIdentity> pins = new HashMap<>();
        int lineNumber = 0;
        for (String line : contents.lines().toList()) {
            lineNumber++;
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            HostKeyIdentity identity = parseLine(line, lineNumber);
            HostKeyIdentity saved = pins.putIfAbsent(identity.address(), identity);
            if (saved != null && !saved.sameKey(identity)) {
                throw new IOException("Conflicting SSH known-hosts records at line " + lineNumber);
            }
        }
        return new Snapshot(contents, pins);
    }

    private static HostKeyIdentity parseLine(String line, int lineNumber) throws IOException {
        String[] fields = line.split("\\s+");
        if (fields.length == 3) {
            try {
                HostKeyAddress address = HostKeyAddress.parseStored(fields[0]);
                return new HostKeyIdentity(address.host(), address.port(), fields[1], fields[2]);
            } catch (IllegalArgumentException invalid) {
                // The record can contain untrusted data. Report only the line number.
            }
        }
        throw new IOException("Invalid SSH known-hosts record at line " + lineNumber);
    }

    private record Snapshot(String contents, Map<HostKeyAddress, HostKeyIdentity> pins) { }
}
