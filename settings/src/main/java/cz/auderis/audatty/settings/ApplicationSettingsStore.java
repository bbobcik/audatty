package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ApplicationSettingsStore {

    private final Path path;
    private final ObjectMapper objectMapper;

    public ApplicationSettingsStore(Path path, SettingsJsonMapper mapper) {
        this.path = path;
        this.objectMapper = mapper.objectMapper();
    }

    public ApplicationSettings load() throws IOException {
        if (!Files.exists(path)) {
            return ApplicationSettings.defaults();
        }
        return objectMapper.readValue(path.toFile(), ApplicationSettings.class);
    }

    public void save(ApplicationSettings settings) throws IOException {
        Files.createDirectories(path.getParent());
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(path.toFile(), settings);
    }
}
