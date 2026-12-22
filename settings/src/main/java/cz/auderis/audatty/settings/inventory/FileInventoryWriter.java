package cz.auderis.audatty.settings.inventory;

import com.fasterxml.jackson.databind.node.ObjectNode;
import cz.auderis.audatty.settings.InventoryFacet;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;

import static cz.auderis.audatty.settings.inventory.FileInventoryException.Reason.*;
import static cz.auderis.audatty.settings.inventory.FileInventoryReader.JSON;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardCopyOption.ATOMIC_MOVE;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;
import static java.nio.file.StandardOpenOption.WRITE;

/** Writes one inventory document that {@link FileInventoryReader} accepts. */
public final class FileInventoryWriter {

    /** Replaces the destination only after the whole document is written; a refused export leaves it unchanged. */
    public void write(Path destination, SavedProfileExport export) throws FileInventoryException {
        Objects.requireNonNull(destination);
        if (!export.rejected().isEmpty()) {
            throw new FileInventoryException(EXPORT_INVALID_PROFILE);
        }
        byte[] contents = serialize(export.profiles());
        try {
            publish(destination.toAbsolutePath(), contents);
        } catch (IOException | RuntimeException failure) {
            throw new FileInventoryException(EXPORT_WRITE_FAILED);
        }
    }

    private static byte[] serialize(List<FileInventoryProfile> profiles) throws FileInventoryException {
        if (profiles.size() > FileInventorySnapshot.MAX_PROFILES) {
            throw new FileInventoryException(EXPORT_TOO_MANY_ROWS);
        }
        var root = JSON.createObjectNode();
        root.put("schemaVersion", FileInventoryReader.SCHEMA_VERSION);
        var rows = root.putArray("profiles");
        var ids = new HashSet<String>();
        for (FileInventoryProfile profile : profiles) {
            if (!ids.add(profile.id())) {
                throw new FileInventoryException(EXPORT_DUPLICATE_ID);
            }
            var row = rows.addObject();
            putConnection(row, profile);
            if (!profile.facets().isEmpty()) {
                putFacets(row.putObject("metadata"), profile);
            }
        }
        byte[] contents;
        try {
            contents = JSON.writerWithDefaultPrettyPrinter().writeValueAsBytes(root);
        } catch (IOException failure) {
            throw new FileInventoryException(EXPORT_WRITE_FAILED);
        }
        if (contents.length > FileInventoryReader.MAX_BYTES) {
            throw new FileInventoryException(EXPORT_TOO_LARGE);
        }
        return contents;
    }

    static void putConnection(ObjectNode row, FileInventoryProfile profile) {
        row.put("id", profile.id());
        row.put("name", profile.name());
        row.put("host", profile.host());
        row.put("port", profile.port());
        if (!profile.account().isEmpty()) {
            row.put("account", profile.account());
        }
    }

    static void putFacets(ObjectNode metadata, FileInventoryProfile profile) {
        for (InventoryFacet descriptor : InventoryFacet.values()) {
            var values = profile.facets().get(descriptor.id());
            if (values == null) {
                continue;
            }
            if (descriptor.multiple()) {
                var entries = metadata.putArray(descriptor.id());
                values.forEach(entries::add);
            } else {
                metadata.put(descriptor.id(), values.getFirst());
            }
        }
    }

    private static void publish(Path destination, byte[] contents) throws IOException {
        if (Files.exists(destination, NOFOLLOW_LINKS) && !Files.isRegularFile(destination, NOFOLLOW_LINKS)) {
            throw new IOException("Export destination is not a regular file");
        }
        Path staged = Files.createTempFile(destination.getParent(), ".audatty-inventory-", ".tmp");
        try {
            Files.write(staged, contents);
            try (var channel = FileChannel.open(staged, WRITE, NOFOLLOW_LINKS)) {
                channel.force(true);
            }
            try {
                Files.move(staged, destination, ATOMIC_MOVE, REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(staged, destination, REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(staged);
        }
    }
}
