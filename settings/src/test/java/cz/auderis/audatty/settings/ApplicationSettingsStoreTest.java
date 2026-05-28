package cz.auderis.audatty.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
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
        TerminalPreferences preferences = new TerminalPreferences(
                "JetBrains Mono",
                16,
                TerminalThemeName.LIGHT,
                CursorStyle.BAR,
                500,
                PastePolicy.PASTE_IMMEDIATELY);
        ApplicationSettings settings = new ApplicationSettings("Audatty", "host", 2022, "user", "C:\\keys\\id.txt", 500, preferences);

        // When
        store.save(settings);

        // Then
        assertThat(store.load()).isEqualTo(settings);
    }

    @Test
    void shouldLoadPhaseOneSettingsWithDefaultTerminalPreferences() throws Exception {
        // Given
        Path settingsFile = tempDir.resolve("settings.json");
        Files.writeString(settingsFile, """
                {
                  "applicationName": "Audatty",
                  "lastHost": "host",
                  "lastPort": 2022,
                  "lastUsername": "user",
                  "lastPrivateKeyFile": "C:/keys/id.txt",
                  "scrollbackSize": 750
                }
                """);
        ApplicationSettingsStore store = new ApplicationSettingsStore(settingsFile, new SettingsJsonMapper());

        // When
        ApplicationSettings settings = store.load();

        // Then
        assertThat(settings.terminalPreferences())
                .isEqualTo(TerminalPreferences.defaults().withScrollbackSize(750));
        assertThat(settings.scrollbackSize()).isEqualTo(750);
        assertThat(settings.mcpSettings()).isEqualTo(McpSettings.defaults());
        assertThat(settings.inputSequences()).isEmpty();
    }

    @Test
    void shouldDefaultMissingSavedServerMcpAccessToDisabled() throws Exception {
        // Given
        Path settingsFile = tempDir.resolve("settings.json");
        Files.writeString(settingsFile, """
                {
                  "applicationName": "Audatty",
                  "lastPort": 22,
                  "rootGroup": {
                    "id": "root",
                    "name": "Connections",
                    "servers": [
                      {
                        "id": "server-1",
                        "name": "Server",
                        "host": "example.test",
                        "port": 22
                      }
                    ]
                  }
                }
                """);
        ApplicationSettingsStore store = new ApplicationSettingsStore(settingsFile, new SettingsJsonMapper());

        // When
        ApplicationSettings settings = store.load();

        // Then
        assertThat(settings.rootGroup().servers())
                .singleElement()
                .extracting(SavedServerProfile::mcpAccessEnabled)
                .isEqualTo(false);
    }
}
