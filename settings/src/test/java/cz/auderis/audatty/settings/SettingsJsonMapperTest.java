package cz.auderis.audatty.settings;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides settings json mapper test behavior for persisted settings code.
 */

class SettingsJsonMapperTest {

    /**
     * Coordinates the should round trip application settings helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRoundTripApplicationSettings() throws Exception {
        // Given
        ObjectMapper mapper = new SettingsJsonMapper().objectMapper();
        ApplicationSettings settings = ApplicationSettings.defaults()
                                                          .withInputSequences(List.of(new InputSequence("seq-1", "List files", "ls -la\n")));
        SavedServerProfile profile = new SavedServerProfile(
                "server-1",
                "Prod",
                "prod.example.test",
                22,
                "ops",
                SavedServerAuthentication.PUBLIC_KEY,
                "id_ed25519",
                "",
                "Incident Bridge",
                InheritableTerminalPreferences.empty(),
                McpAccessPreset.CONTROL_AND_PROBES,
                new AntiIdleSettings(true, 60, " \b"),
                new SshKeepaliveSettings(true, 30),
                List.of(new PortForwardingRule(
                        "forward-1",
                        "web",
                        PortForwardingKind.LOCAL,
                        true,
                        "127.0.0.1",
                        8080,
                        "target.example.test",
                        80)));
        settings = new ApplicationSettings(
                settings.applicationName(),
                settings.lastHost(),
                settings.lastPort(),
                settings.lastUsername(),
                settings.lastPrivateKeyFile(),
                settings.scrollbackSize(),
                settings.terminalPreferences(),
                null,
                new ConnectionGroup(
                        "root",
                        "Connections",
                        InheritableTerminalPreferences.empty(),
                        InheritableAuthenticationSettings.empty(),
                        List.of(),
                        List.of(profile)),
                settings.mcpSettings(),
                settings.inputSequences(),
                settings.presentationSettings(),
                List.of(new SensitiveTextEntry("secret-1", "Root password", "correct horse battery staple")),
                new UiLayoutSettings(1280, 800, 340, true, List.of("application", "group:internal:root"), "server:internal:server-1"));

        // When
        String json = mapper.writeValueAsString(settings);
        ApplicationSettings restored = mapper.readValue(json, ApplicationSettings.class);

        // Then
        assertThat(restored).isEqualTo(settings);
    }

    /**
     * Verifies that old settings files without GUI layout state still load.
     */
    @Test
    void shouldDefaultMissingUiLayoutSettings() throws Exception {
        // Given
        ObjectMapper mapper = new SettingsJsonMapper().objectMapper();
        String json = """
                {
                  "applicationName": "Audatty",
                  "lastHost": "",
                  "lastPort": 22,
                  "lastUsername": "",
                  "lastPrivateKeyFile": "",
                  "scrollbackSize": 1000
                }
                """;

        // When
        ApplicationSettings restored = mapper.readValue(json, ApplicationSettings.class);

        // Then
        assertThat(restored.uiLayoutSettings()).isEqualTo(UiLayoutSettings.defaults());
    }
}
