package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ConnectionGroupChange;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.GroupEdits;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.InheritableAuthenticationSettings;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.PastePolicy;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ConnectionGroupChangeTest {
    private static final SavedServerProfile PROFILE = new SavedServerProfile(
            "profile", "Profile", "example.test", 22, "operator", null, "", "", null);

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void previewsMovesWithRedactedKeyChangesAndPastePolicyOrigins(boolean moveGroup) {
        var settings = settings(false);
        var tree = settings.configurationTree();
        var after = moveGroup ? GroupEdits.move(tree, key("nested"), key("destination"))
                : GroupEdits.moveProfile(tree, new ProfileIdentity("internal", PROFILE.id()), key("destination"));

        var impacts = ConnectionGroupChange.preview(settings, after);

        assertThat(impacts).singleElement().satisfies(impact -> {
            assertThat(impact.profile().profileId()).isEqualTo(PROFILE.id());
            assertThat(impact.beforePath()).isEqualTo("Connections / origin / nested");
            assertThat(impact.afterPath()).isEqualTo("Connections / destination" + (moveGroup ? " / nested" : ""));
            assertThat(impact.changes()).satisfiesExactly(
                    change -> assertThat(change).isEqualTo(new ConnectionGroupChange.ChangedField(
                            "Authentication", "public key (origin)", "public key (destination)")),
                    change -> {
                        assertThat(change.label()).isEqualTo("Private key file");
                        assertThat(change.before()).contains("origin");
                        assertThat(change.after()).contains("destination", "Different configured key");
                    },
                    change -> {
                        assertThat(change.label()).isEqualTo("Paste policy");
                        assertThat(change.before()).contains("reject multiline");
                        assertThat(change.after()).contains("confirm multiline");
                    });
            assertThat(impact.changes().toString()).doesNotContain("hidden-origin-key", "hidden-destination-key");
        });
    }

    @Test
    void refusesToPreviewAnAffectedDuplicateIdentity() {
        var settings = settings(true);
        var after = GroupEdits.move(settings.configurationTree(), key("nested"), key("destination"));

        assertThatIllegalArgumentException().isThrownBy(() -> ConnectionGroupChange.preview(settings, after))
                .withMessageContaining("ambiguous");
    }

    @Test
    void findsStableDestinationsAndAncestorPaths() {
        var destinations = ConnectionGroupChange.destinations(settings(false).rootGroup());

        assertThat(destinations).extracting(ConnectionGroupChange.Destination::group)
                .containsExactly(key("root"), key("origin"), key("nested"), key("destination"));
        assertThat(destinations.get(2).path()).isEqualTo("Connections / origin / nested");
        assertThat(destinations.get(2).ancestors()).containsExactly(key("root"), key("origin"));
    }

    @Test
    void reportsInheritedOriginChangesEvenWhenTheResolvedValuesMatch() {
        var origin = group("origin", PastePolicy.CONFIRM_MULTILINE, "same-key", List.of(), List.of(PROFILE));
        var destination = group("destination", PastePolicy.CONFIRM_MULTILINE, "same-key", List.of(), List.of());
        var settings = settingsWithGroups(origin, destination);
        var after = GroupEdits.remove(settings.configurationTree(), key("origin"), key("destination"));

        assertThat(ConnectionGroupChange.preview(settings, after)).singleElement()
                .satisfies(impact -> assertThat(impact.changes()).contains(
                        new ConnectionGroupChange.ChangedField("Paste policy", "confirm multiline (origin)",
                                "confirm multiline (destination)")));
    }

    private static ApplicationSettings settings(boolean duplicate) {
        var nested = new ConnectionGroup("nested", "nested", null, List.of(), List.of(PROFILE));
        var origin = group("origin", PastePolicy.REJECT_MULTILINE, "hidden-origin-key", List.of(nested), List.of());
        var destination = group("destination", PastePolicy.CONFIRM_MULTILINE, "hidden-destination-key", List.of(),
                duplicate ? List.of(PROFILE) : List.of());
        return settingsWithGroups(origin, destination);
    }

    private static ApplicationSettings settingsWithGroups(ConnectionGroup origin, ConnectionGroup destination) {
        var root = new ConnectionGroup("root", "Connections", null, List.of(origin, destination), List.of());
        var settings = ApplicationSettings.defaults();
        return settings.withConfigurationTree(settings.configurationTree().withInternalRoot(root));
    }

    private static ConnectionGroup group(String id, PastePolicy paste, String key, List<ConnectionGroup> groups,
                                         List<SavedServerProfile> profiles) {
        var terminal = new InheritableTerminalPreferences(null, null, null, null, null, paste, null, null, null, null);
        var authentication = new InheritableAuthenticationSettings(SavedServerAuthentication.PUBLIC_KEY, key);
        return new ConnectionGroup(id, id, terminal, authentication, groups, profiles);
    }

    private static GroupIdentity key(String id) {
        return new GroupIdentity("internal", id);
    }
}
