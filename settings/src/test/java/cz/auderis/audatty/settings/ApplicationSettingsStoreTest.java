package cz.auderis.audatty.settings;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides application settings store test behavior for persisted settings code.
 */

class ApplicationSettingsStoreTest {

    @TempDir
    Path tempDir;

    @ParameterizedTest
    @CsvSource({"Monospaced,,DejaVu Sans Mono", "Monospaced,Monospaced.bold,Monospaced",
            "JetBrains Mono,,JetBrains Mono", ",,DejaVu Sans Mono"})
    void migratesOnlyTheOldApplicationDefault(String family, String face, String expected) throws Exception {
        var file = tempDir.resolve("settings.json");
        var mapper = new SettingsJsonMapper();
        var root = mapper.objectMapper().createObjectNode().put("applicationName", "Audatty").put("lastPort", 22);
        root.putObject("terminalPreferences").put("fontFamily", family).put("fontFace", face).put("fontSize", 18);
        Files.writeString(file, root.toString());
        var store = new ApplicationSettingsStore(file, mapper);

        var loaded = store.load();
        assertThat(loaded.terminalPreferences().fontFamily()).isEqualTo(expected);
        assertThat(loaded.terminalPreferences().fontFace()).isEqualTo(face);
        assertThat(loaded.terminalPreferences().fontSize()).isEqualTo(18);
        assertThat(Files.readString(file)).isEqualTo(root.toString());
        store.save(loaded);
        assertThat(store.load()).isEqualTo(loaded);
    }

    @Test
    void keepsMonospacedWhenExplicitlySavedByThisVersion() throws Exception {
        var store = new ApplicationSettingsStore(tempDir.resolve("settings.json"), new SettingsJsonMapper());
        var preferences = new TerminalPreferences("Monospaced", 14, null, null, 1000, null);
        var settings = new ApplicationSettings("Audatty", "", 22, "", "", 1000, preferences);

        store.save(settings);

        assertThat(store.load().terminalPreferences()).isEqualTo(preferences);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"applicationName\":\"Audatty\",",
            "{\"applicationName\":\"Audatty\",\"lastPort\":\"not a number\",\"configurationTree\":{\"version\":2,\"sources\":[]}}"})
    void neverReplacesSettingsThatCannotBeLoaded(String stored) throws Exception {
        Path file = tempDir.resolve("settings.json");
        Files.writeString(file, stored);
        var store = new ApplicationSettingsStore(file, new SettingsJsonMapper());

        assertThatThrownBy(store::load).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> store.save(ApplicationSettings.defaults())).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> store.saveSftpNavigation(SftpNavigationPreferences::empty)).isInstanceOf(IOException.class);

        assertThat(file).hasContent(stored);
    }

    @Test
    void keepsSettingsThatWereRepairedWhileTheApplicationUsedOthers() throws Exception {
        Path file = tempDir.resolve("settings.json");
        var store = new ApplicationSettingsStore(file, new SettingsJsonMapper());
        store.keepStoredSettings();
        new ApplicationSettingsStore(file, new SettingsJsonMapper()).save(ApplicationSettings.defaults());
        String repaired = Files.readString(file);

        assertThatThrownBy(() -> store.save(ApplicationSettings.defaults())).isInstanceOf(IOException.class);

        assertThat(store.storedSettingsKept()).isTrue();
        assertThat(file).hasContent(repaired);
    }

    @Test
    void shouldReturnDefaultsWhenSettingsFileDoesNotExist() throws Exception {
        // Given
        ApplicationSettingsStore store = new ApplicationSettingsStore(tempDir.resolve("settings.json"), new SettingsJsonMapper());

        // When / Then
        assertThat(store.load()).isEqualTo(ApplicationSettings.defaults());
    }

    /**
     * Coordinates the should save and load settings helper behavior for the surrounding workflow.
     */
    @Test
    void shouldSaveAndLoadSettings() throws Exception {
        // Given
        ApplicationSettingsStore store = new ApplicationSettingsStore(tempDir.resolve("settings.json"), new SettingsJsonMapper());
        TerminalPreferences preferences = new TerminalPreferences(
                "JetBrains Mono",
                16,
                TerminalThemeName.LIGHT,
                CursorStyle.BAR,
                FontRenderingMode.ANTIALIAS,
                500,
                PastePolicy.PASTE_IMMEDIATELY,
                null, null, null, null, "vt-xterm", 4, "JetBrains Mono Light");
        ApplicationSettings settings = new ApplicationSettings("Audatty", "host", 2022, "user", "C:\\keys\\id.txt", 500, preferences);

        // When
        store.save(ApplicationSettings.defaults());
        store.save(settings);

        // Then
        assertThat(store.load()).isEqualTo(settings);
    }

    @Test
    void shouldKeepPreviousSettingsWhenSerializationFailsMidway() throws IOException {
        Path settingsFile = tempDir.resolve("settings.json");
        var store = new ApplicationSettingsStore(settingsFile, new SettingsJsonMapper());
        var original = ApplicationSettings.defaults();
        store.save(original);

        var failingMapper = new SettingsJsonMapper();
        failingMapper.objectMapper().registerModule(new SimpleModule().addSerializer(
                ApplicationSettings.class, new JsonSerializer<ApplicationSettings>() {
                    @Override
                    public void serialize(ApplicationSettings value, JsonGenerator generator, SerializerProvider serializers)
                            throws IOException {
                        generator.writeStartObject();
                        generator.writeStringField("applicationName", "incomplete");
                        generator.flush();
                        throw new IOException("simulated write failure");
                    }
                }));
        var failingStore = new ApplicationSettingsStore(settingsFile, failingMapper);

        assertThatIOException().isThrownBy(() -> failingStore.save(original));
        assertThat(store.load()).isEqualTo(original);
        try (var files = Files.list(tempDir)) {
            assertThat(files.toList()).containsExactly(settingsFile);
        }
    }

    /**
     * Coordinates the should load phase one settings with default terminal preferences helper behavior for the surrounding workflow.
     */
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
        assertThat(settings.terminalPreferences()).isEqualTo(TerminalPreferences.defaults().withScrollbackSize(1_000));
        assertThat(settings.scrollbackSize()).isEqualTo(1_000);
        assertThat(settings.mcpSettings()).isEqualTo(McpSettings.defaults());
        assertThat(settings.inputSequences()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({",10000", "1000,1000", "200000,200000"})
    void roundTripsAnExplicitScrollbackSizeAndDefaultsAMissingSize(Integer configured, int expected) throws Exception {
        var file = tempDir.resolve("settings.json");
        var mapper = new SettingsJsonMapper();
        var document = mapper.objectMapper().createObjectNode().put("applicationName", "Audatty").put("lastPort", 22);
        document.putObject("terminalPreferences").put("fontSize", 18);
        if (configured != null) document.put("scrollbackSize", configured);
        Files.writeString(file, document.toString());
        var store = new ApplicationSettingsStore(file, mapper);

        var settings = store.load();
        store.save(settings);

        assertThat(store.load().terminalPreferences().scrollbackSize()).isEqualTo(expected);
    }

    /**
     * Coordinates the should default missing saved server mcp access to disabled helper behavior for the surrounding workflow.
     */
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
        assertThat(settings.rootGroup()
                           .servers())
                .singleElement()
                .extracting(SavedServerProfile::mcpAccessEnabled)
                .isEqualTo(false);
        assertThat(settings.rootGroup()
                           .servers())
                .singleElement()
                .extracting(SavedServerProfile::mcpAccessPreset)
                .isEqualTo(McpAccessPreset.OFF);
        assertThat(settings.configurationTree()
                           .internalRootGroup()
                           .servers())
                .singleElement()
                .extracting(SavedServerProfile::name)
                .isEqualTo("Server");
    }

    /**
     * Coordinates the should map legacy saved server mcp access flag to read only preset helper behavior for the surrounding workflow.
     */
    @Test
    void shouldMapLegacySavedServerMcpAccessFlagToReadOnlyPreset() throws Exception {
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
                        "port": 22,
                        "mcpAccessEnabled": true
                      }
                    ]
                  }
                }
                """);
        ApplicationSettingsStore store = new ApplicationSettingsStore(settingsFile, new SettingsJsonMapper());

        // When
        ApplicationSettings settings = store.load();

        // Then
        assertThat(settings.rootGroup()
                           .servers())
                .singleElement()
                .extracting(SavedServerProfile::mcpAccessPreset)
                .isEqualTo(McpAccessPreset.READ_ONLY);
    }

    @Test
    void shouldWriteNewConfigurationTreeShapeAfterLoadingLegacyRootGroup() throws Exception {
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
        store.save(store.load());

        // Then
        String json = Files.readString(settingsFile);
        assertThat(json).contains("\"configurationTree\"");
        assertThat(json).doesNotContain("\n  \"rootGroup\"");
        assertThat(store.load().configurationTree().organization()).isEqualTo(OrganizationSettings.empty());
    }

    @Test
    void shouldRetainOrganizationAfterAnUnrelatedSave() throws Exception {
        var store = new ApplicationSettingsStore(tempDir.resolve("settings.json"), new SettingsJsonMapper());
        var application = ApplicationSettings.defaults();
        var tree = application.configurationTree();
        var organization = OrganizationSettings.empty().withTag(
                new TagDefinition("id", "Triage", null).withPlatform(new TagPlatform("alpine", "3.20")));
        store.save(application.withConfigurationTree(tree.withOrganization(organization)));

        store.save(store.load().withInputSequences(List.of(new InputSequence("seq", "List files", "ls"))));

        assertThat(store.load().configurationTree().organization()).isEqualTo(organization);
    }
}
