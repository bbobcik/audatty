package cz.auderis.audatty.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SftpNavigationPreferencesTest {
    @Test
    void shouldSaveNavigationWithoutRevertingTheLatestUnrelatedSettings(@TempDir Path home) throws Exception {
        var store = new ApplicationSettingsStore(home.resolve("settings.json"), new SettingsJsonMapper());
        var baseline = store.load();
        store.save(baseline.withUiLayoutSettings(baseline.uiLayoutSettings().withShowFirstOpenSshAliasOnly(true)));
        var location = new SftpNavigationPreferences.Location(SftpNavigationPreferences.EndpointKey.local(), "/var/tmp");
        var latest = SftpNavigationPreferences.empty().remember(location);

        store.saveSftpNavigation(() -> latest);

        var reloaded = store.load();
        assertThat(reloaded.uiLayoutSettings().showFirstOpenSshAliasOnly()).isTrue();
        assertThat(reloaded.systemPreferences().sftpNavigation()).isEqualTo(latest);
    }

    @Test
    void shouldPreserveNavigationAcrossSettingsSaves(@TempDir Path home) throws Exception {
        var store = new ApplicationSettingsStore(home.resolve("settings.json"), new SettingsJsonMapper());
        var baseline = store.load();
        assertThat(baseline.systemPreferences().sftpNavigation()).isEqualTo(SftpNavigationPreferences.empty());
        var endpoint = new SftpNavigationPreferences.EndpointKey("node", "EXAMPLE.test", 22, "operator");
        var location = new SftpNavigationPreferences.Location(endpoint, "/srv");
        var bookmark = new SftpNavigationPreferences.Bookmark("Work", location, null);
        var navigation = SftpNavigationPreferences.empty().remember(location).withBookmarks(List.of(bookmark));
        var changed = baseline.systemPreferences().withSftpNavigation(navigation);

        store.save(baseline.withSystemPreferences(changed.withSessionAttention(changed.sessionAttention())));

        assertThat(store.load().systemPreferences().sftpNavigation()).isEqualTo(navigation);
        assertThat(navigation.last(new SftpNavigationPreferences.EndpointKey("node", "example.test", 22, "operator")))
                .contains(location);
        assertThat(navigation.last(new SftpNavigationPreferences.EndpointKey("node", "example.test", 22, "other"))).isEmpty();
    }
}
