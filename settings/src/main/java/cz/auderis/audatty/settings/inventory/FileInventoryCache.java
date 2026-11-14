package cz.auderis.audatty.settings.inventory;

import cz.auderis.audatty.settings.InventoryFacet;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;

import static cz.auderis.audatty.settings.inventory.FileInventoryException.Reason.CACHE_UNREADABLE;
import static cz.auderis.audatty.settings.inventory.FileInventoryException.Reason.CACHE_WRITE_FAILED;
import static cz.auderis.audatty.settings.inventory.FileInventoryReader.JSON;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.WRITE;

/** Stores only normalized last-successful inventory snapshots in the current Audatty profile. */
public final class FileInventoryCache {
    private static final int MAX_CACHE_BYTES = FileInventoryReader.MAX_BYTES + 1024 * 1024;
    private static final Set<String> FIELDS = Set.of("schemaVersion", "key", "loadedAt", "profiles");

    private final Path directory;

    public FileInventoryCache(Path directory) {
        this.directory = directory.toAbsolutePath().normalize();
    }

    /** Cache data may be used for stale browsing under the matching declaration. */
    public Optional<FileInventorySnapshot> load(String sourceId, Path location) throws FileInventoryException {
        String key = cacheKey(sourceId, location);
        try {
            if (Files.isSymbolicLink(directory)) {
                throw new FileInventoryException(CACHE_UNREADABLE);
            }
            byte[] bytes = FileInventoryReader.readBytes(directory.resolve(key + ".json"), MAX_CACHE_BYTES);
            var root = FileInventoryReader.parse(bytes);
            if (!root.isObject() || !FileInventoryReader.supportedVersion(root.path("schemaVersion"))
                    || !key.equals(root.path("key").textValue()) || !root.path("loadedAt").isTextual()) {
                throw new FileInventoryException(CACHE_UNREADABLE);
            }
            FileInventoryReader.requireFields(root, FIELDS, 0);
            var loadedAt = Instant.parse(root.path("loadedAt").textValue());
            return Optional.of(FileInventoryReader.snapshot(root.path("profiles"), loadedAt, true));
        } catch (NoSuchFileException missing) {
            return Optional.empty();
        } catch (IOException | RuntimeException failure) {
            throw new FileInventoryException(CACHE_UNREADABLE);
        }
    }

    public void save(String sourceId, Path location, FileInventorySnapshot snapshot) throws FileInventoryException {
        String key = cacheKey(sourceId, location);
        try {
            var root = JSON.createObjectNode();
            root.put("schemaVersion", FileInventoryReader.SCHEMA_VERSION);
            root.put("key", key);
            root.put("loadedAt", snapshot.loadedAt().toString());
            var rows = root.putArray("profiles");
            for (FileInventoryProfile profile : snapshot.profiles()) {
                var row = rows.addObject();
                row.put("id", profile.id());
                row.put("name", profile.name());
                row.put("host", profile.host());
                row.put("port", profile.port());
                if (!profile.account().isEmpty()) {
                    row.put("account", profile.account());
                }
                var metadata = row.putObject("metadata");
                var invalid = row.putArray("invalidFacets");
                for (InventoryFacet descriptor : InventoryFacet.values()) {
                    String id = descriptor.id();
                    var values = profile.facets().get(id);
                    if (values != null) {
                        if (descriptor.multiple()) {
                            var entries = metadata.putArray(id);
                            values.forEach(entries::add);
                        } else {
                            metadata.put(id, values.getFirst());
                        }
                    } else if (profile.invalidFacets().contains(id)) {
                        invalid.add(id);
                    }
                }
            }
            write(key, root);
        } catch (IOException | RuntimeException failure) {
            throw new FileInventoryException(CACHE_WRITE_FAILED);
        }
    }

    private void write(String key, com.fasterxml.jackson.databind.node.ObjectNode document) throws IOException {
        Files.createDirectories(directory);
        if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) {
            throw new FileInventoryException(CACHE_WRITE_FAILED);
        }
        Path staged = Files.createTempFile(directory, ".inventory-", ".tmp");
        boolean published = false;
        try {
            try (var output = Files.newOutputStream(staged, NOFOLLOW_LINKS)) {
                JSON.writeValue(output, document);
            }
            if (Files.size(staged) > MAX_CACHE_BYTES) {
                throw new FileInventoryException(CACHE_WRITE_FAILED);
            }
            try (var channel = FileChannel.open(staged, WRITE, NOFOLLOW_LINKS)) {
                channel.force(true);
            }
            Files.move(staged, directory.resolve(key + ".json"), ATOMIC_MOVE, REPLACE_EXISTING);
            published = true;
        } finally {
            if (!published) {
                Files.deleteIfExists(staged);
            }
        }
    }

    private static String cacheKey(String sourceId, Path location) {
        try {
            byte[] id = sourceId.getBytes(StandardCharsets.UTF_8);
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(id.length).array());
            digest.update(id);
            return HexFormat.of().formatHex(digest.digest(location.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }
}
