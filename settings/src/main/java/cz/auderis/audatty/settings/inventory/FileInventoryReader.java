package cz.auderis.audatty.settings.inventory;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import cz.auderis.audatty.settings.InventoryFacet;
import cz.auderis.audatty.settings.SettingsJsonMapper;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static cz.auderis.audatty.settings.inventory.FileInventoryException.Reason.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** Parses one bounded, UTF-8 inventory document into an immutable snapshot. */
public final class FileInventoryReader {
    static final int MAX_BYTES = 4 * 1024 * 1024;
    static final int MAX_PROFILES = 10_000;
    static final int SCHEMA_VERSION = 1;
    static final ObjectMapper JSON = new SettingsJsonMapper().objectMapper();

    private static final Set<String> DOCUMENT_FIELDS = Set.of("schemaVersion", "profiles");
    private static final Set<String> PROFILE_FIELDS = Set.of("id", "name", "host", "port", "account", "metadata");
    private static final Set<String> CACHED_PROFILE_FIELDS = Set.of("id", "name", "host", "port", "account", "metadata", "invalidFacets");

    public FileInventorySnapshot read(Path path, Instant loadedAt) throws FileInventoryException {
        Objects.requireNonNull(path);
        Objects.requireNonNull(loadedAt);
        byte[] contents;
        try {
            contents = readBytes(path, MAX_BYTES);
        } catch (FileInventoryException failure) {
            throw failure;
        } catch (IOException | SecurityException failure) {
            throw new FileInventoryException(SOURCE_UNREADABLE);
        }

        JsonNode document = parse(contents);
        if (!document.isObject() || !supportedVersion(document.path("schemaVersion"))) {
            throw new FileInventoryException(INVALID_SCHEMA);
        }
        requireFields(document, DOCUMENT_FIELDS, 0);
        return snapshot(document.path("profiles"), loadedAt, false);
    }

    static byte[] readBytes(Path path, int limit) throws IOException {
        var attributes = Files.readAttributes(path, BasicFileAttributes.class, NOFOLLOW_LINKS);
        if (!attributes.isRegularFile()) {
            throw new FileInventoryException(SOURCE_UNREADABLE);
        }
        if (attributes.size() > limit) {
            throw new FileInventoryException(TOO_LARGE);
        }
        try (var input = Files.newInputStream(path, NOFOLLOW_LINKS)) {
            byte[] result = input.readNBytes(limit + 1);
            if (result.length > limit) {
                throw new FileInventoryException(TOO_LARGE);
            }
            return result;
        }
    }

    static JsonNode parse(byte[] bytes) throws FileInventoryException {
        try {
            String contents = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            if (contents.startsWith("\uFEFF")) {
                contents = contents.substring(1);
            }
            return JSON.readTree(contents);
        } catch (IOException | RuntimeException failure) {
            throw new FileInventoryException(INVALID_JSON);
        }
    }

    static boolean supportedVersion(JsonNode version) {
        return version.isIntegralNumber() && version.canConvertToInt() && version.intValue() == SCHEMA_VERSION;
    }

    static void requireFields(JsonNode object, Set<String> allowed, int rowNumber) throws FileInventoryException {
        for (var fields = object.fieldNames(); fields.hasNext();) {
            if (!allowed.contains(fields.next())) {
                throw new FileInventoryException(UNKNOWN_FIELD, rowNumber);
            }
        }
    }

    static FileInventorySnapshot snapshot(JsonNode rows, Instant loadedAt, boolean cached) throws FileInventoryException {
        if (!rows.isArray()) {
            throw new FileInventoryException(INVALID_SCHEMA);
        }
        if (rows.size() > MAX_PROFILES) {
            throw new FileInventoryException(TOO_MANY_ROWS);
        }
        var profiles = new ArrayList<FileInventoryProfile>(rows.size());
        var ids = new HashSet<String>();
        for (JsonNode row : rows) {
            int rowNumber = profiles.size() + 1;
            FileInventoryProfile profile = readProfile(row, rowNumber, cached);
            if (!ids.add(profile.id())) {
                throw new FileInventoryException(DUPLICATE_ID, rowNumber);
            }
            profiles.add(profile);
        }
        return new FileInventorySnapshot(loadedAt, profiles);
    }

    private static FileInventoryProfile readProfile(JsonNode row, int rowNumber, boolean cached) throws FileInventoryException {
        if (!row.isObject()) {
            throw new FileInventoryException(INVALID_ROW, rowNumber);
        }
        requireFields(row, cached ? CACHED_PROFILE_FIELDS : PROFILE_FIELDS, rowNumber);
        String id = row.path("id").textValue();
        String name = row.path("name").textValue();
        String host = row.path("host").textValue();
        JsonNode port = row.path("port");
        var accountNode = row.path("account");
        String account = accountNode.isMissingNode() ? "" : accountNode.textValue();
        if (!port.isIntegralNumber() || !port.canConvertToInt()
                || !accountNode.isMissingNode() && !FileInventoryProfile.validText(account)) {
            throw new FileInventoryException(INVALID_ROW, rowNumber);
        }

        var facets = new HashMap<String, List<String>>();
        var invalid = new HashSet<String>();
        readMetadata(row.path("metadata"), rowNumber, facets, invalid);
        if (cached) {
            if (!invalid.isEmpty()) {
                throw new FileInventoryException(INVALID_ROW, rowNumber);
            }
            readCachedFacetStatus(row.path("invalidFacets"), rowNumber, invalid);
        }
        try {
            return new FileInventoryProfile(id, name, host, port.intValue(), account, facets, invalid);
        } catch (IllegalArgumentException failure) {
            throw new FileInventoryException(INVALID_ROW, rowNumber);
        }
    }

    private static void readMetadata(JsonNode metadata, int rowNumber, HashMap<String, List<String>> facets,
                                     Set<String> invalid) throws FileInventoryException {
        if (metadata.isMissingNode()) {
            return;
        }
        if (!metadata.isObject()) {
            throw new FileInventoryException(INVALID_ROW, rowNumber);
        }
        for (var entry : metadata.properties()) {
            String field = entry.getKey();
            InventoryFacet descriptor = InventoryFacet.byId(field)
                    .orElseThrow(() -> new FileInventoryException(UNKNOWN_FIELD, rowNumber));
            try {
                List<String> values = readFacetValues(entry.getValue(), descriptor.multiple());
                facets.put(field, descriptor.parseValues(values).serializedValues());
            } catch (IllegalArgumentException rejected) {
                invalid.add(field);
            }
        }
    }

    private static List<String> readFacetValues(JsonNode node, boolean multiple) {
        if (!multiple && node.isTextual() && FileInventoryProfile.validText(node.textValue())) {
            return List.of(node.textValue());
        }
        if (!multiple || !node.isArray()) {
            throw new IllegalArgumentException();
        }
        var values = new ArrayList<String>(node.size());
        for (JsonNode member : node) {
            if (!FileInventoryProfile.validText(member.textValue())) {
                throw new IllegalArgumentException();
            }
            values.add(member.textValue());
        }
        return values;
    }

    private static void readCachedFacetStatus(JsonNode node, int rowNumber, Set<String> invalid) throws FileInventoryException {
        if (!node.isArray()) {
            throw new FileInventoryException(INVALID_ROW, rowNumber);
        }
        for (JsonNode field : node) {
            if (!field.isTextual() || !invalid.add(field.textValue())) {
                throw new FileInventoryException(INVALID_ROW, rowNumber);
            }
        }
    }
}
