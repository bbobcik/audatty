package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.InheritableTerminalPreferences;
import cz.auderis.audatty.settings.SavedServerAuthentication;
import cz.auderis.audatty.settings.SavedServerProfile;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class ProfileChecklistTest {
    @ParameterizedTest
    @CsvSource({"root, a b", "child, b", "empty, ''", "missing, ''"})
    void selectsTheProfilesUnderAGroup(String groupId, String expected) {
        assertThat(ProfileChecklist.profileIdsUnder(tree(), groupId)).isEqualTo(ids(expected));
    }

    @ParameterizedTest
    @CsvSource({"'', a b", "a, a b", "a b, ''", "b, a b"})
    void togglesAWholeBranch(String before, String after) {
        var ticked = new LinkedHashSet<>(ids(before));

        ProfileChecklist.toggle(ProfileChecklist.tree(tree()), ticked);

        assertThat(ticked).containsExactlyInAnyOrderElementsOf(ids(after));
    }

    private static Set<String> ids(String text) {
        return text.isEmpty() ? Set.of() : Set.of(text.split(" "));
    }

    private static ConnectionGroup tree() {
        var child = group("child", List.of(), "b");
        var empty = new ConnectionGroup("empty", "Empty", InheritableTerminalPreferences.empty(), List.of(), List.of());
        return group("root", List.of(child, empty), "a");
    }

    private static ConnectionGroup group(String id, List<ConnectionGroup> groups, String profileId) {
        return new ConnectionGroup(id, id, InheritableTerminalPreferences.empty(), groups, List.of(new SavedServerProfile(
                profileId, profileId, "example.test", 22, "", SavedServerAuthentication.PASSWORD, "", "",
                InheritableTerminalPreferences.empty())));
    }
}
