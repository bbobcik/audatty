package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Provides application settings store behavior for persisted settings code.
 */

@Slf4j
public final class ApplicationSettingsStore {

    private final Path path;
    private final ObjectMapper objectMapper;

    public ApplicationSettingsStore(Path path, SettingsJsonMapper mapper) {
        this.path = path.toAbsolutePath();
        this.objectMapper = mapper.objectMapper();
    }

    /**
     * Handles the load operation.
     */
    public ApplicationSettings load() throws IOException {
        log.trace("Loading application settings path={}", path);
        if (!Files.exists(path)) {
            log.info("Application settings file is not present; using defaults path={}", path);
            return ApplicationSettings.defaults();
        }
        ApplicationSettings settings = objectMapper.readValue(path.toFile(), ApplicationSettings.class);
        log.debug("Application settings loaded path={}", path);
        return settings;
    }

    /**
     * Handles the save operation.
     */
    public void save(ApplicationSettings settings) throws IOException {
        log.trace("Saving application settings path={}", path);
        Path parent = Files.createDirectories(path.getParent());
        Path temporary = Files.createTempFile(parent, ".audatty-settings-", ".tmp");
        try {
            objectMapper.writerWithDefaultPrettyPrinter()
                        .writeValue(temporary.toFile(), settings);
            Files.move(temporary, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupFailure) {
                failure.addSuppressed(cleanupFailure);
            }
            throw failure;
        }
        log.info("Application settings saved path={}", path);
    }
}
