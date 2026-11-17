package cz.auderis.audatty.app.mcp;

import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ApplicationSettingsStore;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.InheritableAuthenticationSettings;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import cz.auderis.audatty.settings.SettingsJsonMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides app mcp connection profile source test behavior for desktop application code.
 */

class AppMcpConnectionProfileSourceTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldExposeOnlySavedServersWithMcpAccessEnabled() throws Exception {
        // Given
        ApplicationSettingsStore store = new ApplicationSettingsStore(tempDir.resolve("settings.json"), new SettingsJsonMapper());
        SavedServerProfile exposed = new SavedServerProfile(
                "enabled",
                "Production",
                "prod.example.test",
                22,
                "ops",
                SavedServerAuthentication.PUBLIC_KEY,
                "C:/keys/prod",
                "",
                InheritableTerminalPreferences.empty(),
                true);
        SavedServerProfile hidden = SavedServerProfile.password("Development", "dev.example.test", 22, "dev");
        ConnectionGroup root = new ConnectionGroup(
                "root",
                "Connections",
                InheritableTerminalPreferences.empty(),
                InheritableAuthenticationSettings.empty(),
                List.of(),
                List.of(exposed, hidden));
        store.save(new ApplicationSettings("Audatty", "", 22, "", "", 1_000, null, root, null));

        // When / Then
        assertThat(new AppMcpConnectionProfileSource(store).listConnectionProfiles())
                .singleElement()
                .satisfies(profile -> {
                    assertThat(profile.id()).isEqualTo("enabled");
                    assertThat(profile.host()).isEqualTo("prod.example.test");
                    assertThat(profile.authentication()).isEqualTo("PUBLIC_KEY");
                });
    }
}
