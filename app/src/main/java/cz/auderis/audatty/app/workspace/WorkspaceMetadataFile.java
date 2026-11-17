package cz.auderis.audatty.app.workspace;

import cz.auderis.audatty.settings.SettingsJsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Optional;

/** Bounded, atomic JSON storage for local workspace metadata. */
final class WorkspaceMetadataFile<T> {
    private static final int MAX_BYTES = 4 * 1024 * 1024;
    private final Path path;
    private final SettingsJsonMapper mapper;
    private final Class<T> type;

    WorkspaceMetadataFile(Path path, SettingsJsonMapper mapper, Class<T> type) {
        this.path = path;
        this.mapper = mapper;
        this.type = type;
    }

    Optional<T> read() throws IOException {
        try (var input = Files.newInputStream(path)) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new IOException("Workspace storage limit exceeded");
            T document = mapper.objectMapper().readerFor(type)
                    .with(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(bytes);
            if (document == null) throw new IOException("Missing workspace document");
            return Optional.of(document);
        } catch (NoSuchFileException missing) {
            return Optional.empty();
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid workspace document", invalid);
        }
    }

    void locked(ReviewedWorkspaceFile.Write update) throws IOException {
        ReviewedWorkspaceFile.whileLocked(path, update);
    }

    void write(T document) throws IOException {
        ReviewedWorkspaceFile.replace(path, mapper.objectMapper().writerWithDefaultPrettyPrinter()
                .writeValueAsBytes(document), MAX_BYTES);
    }
}
