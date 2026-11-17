package cz.auderis.audatty.app.workspace;

import cz.auderis.audatty.app.launch.ConnectionOpenIntent;

import cz.auderis.audatty.settings.SettingsJsonMapper;
import cz.auderis.audatty.settings.UiLayoutSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkspaceProfilesTest {
    @TempDir Path home;

    @Test
    void importsDuplicateRolesAndNeverReimportsADeletedProfile() throws Exception {
        var mapper = new SettingsJsonMapper();
        String reference = "server:internal:gateway";
        new WorkspaceBookmarks(home).save("Operations", List.of(ConnectionOpenIntent.parse(reference)));
        new WorkspaceLayouts(home, mapper).save("Operations", new WorkspaceLayout(List.of(
                new WorkspaceLayout.Slot("Control", reference, null),
                new WorkspaceLayout.Slot("Logs", reference, null)), "Control", null, null,
                UiLayoutSettings.ChromeVisibility.defaults(), null, 250), Optional.empty());

        var store = new WorkspaceProfiles(home, mapper);
        var profile = store.read().profiles().getFirst();
        assertThat(profile.slots()).extracting(WorkspaceProfile.Slot::role).containsExactly("Control", "Logs");
        store.markOpened(profile.id());
        assertThat(store.read().recent()).containsExactly(profile.id());
        store.delete(profile);
        assertThat(new WorkspaceProfiles(home, mapper).read().profiles()).isEmpty();
        assertThatThrownBy(() -> store.replace(profile, profile)).isInstanceOf(WorkspaceProfiles.Conflict.class);
        assertThat(new WorkspaceBookmarks(home).read()).containsKey("Operations");
    }
}
