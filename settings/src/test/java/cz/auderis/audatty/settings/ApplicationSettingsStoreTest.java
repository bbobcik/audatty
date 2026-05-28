package cz.auderis.audatty.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ApplicationSettingsStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldReturnDefaultsWhenSettingsFileDoesNotExist() throws Exception {
        // Given
        ApplicationSettingsStore store = new ApplicationSettingsStore(tempDir.resolve("settings.json"), new SettingsJsonMapper());

        // When / Then
        assertThat(store.load()).isEqualTo(ApplicationSettings.defaults());
    }

    @Test
    void shouldSaveAndLoadSettings() throws Exception {
        // Given
        ApplicationSettingsStore store = new ApplicationSettingsStore(tempDir.resolve("settings.json"), new SettingsJsonMapper());
        ApplicationSettings settings = new ApplicationSettings("Audatty", "host", 2022, "user", "C:\\keys\\id.txt", 500);

        // When
        store.save(settings);

        // Then
        assertThat(store.load()).isEqualTo(settings);
    }
}
