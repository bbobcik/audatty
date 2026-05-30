package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Provides application settings store behavior for persisted settings code.
 */

@Slf4j
public final class ApplicationSettingsStore {

    private final Path path;
    private final ObjectMapper objectMapper;

    public ApplicationSettingsStore(Path path, SettingsJsonMapper mapper) {
        this.path = path;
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
        Files.createDirectories(path.getParent());
        objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValue(path.toFile(), settings);
        log.info("Application settings saved path={}", path);
    }
}
