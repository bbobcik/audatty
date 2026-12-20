package cz.auderis.audatty.settings;

import org.junit.jupiter.api.Test;

import java.util.List;

import static cz.auderis.audatty.settings.DisplayAppearanceProfile.Scope;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DisplayAppearanceProfilesTest {
    @Test
    void roundTripsOldAndNewSettings() throws Exception {
        var mapper = new SettingsJsonMapper().objectMapper();
        var old = mapper.readValue("""
                {"applicationName":"Audatty","lastPort":22,"configurationTree":{"version":2}}
                """, ApplicationSettings.class);
        assertThat(old.configurationTree().displayAppearanceProfiles(Scope.application())).isEmpty();
        assertThat(old.configurationTree().displayPositionPreferences()).isEmpty();
        var first = row("first", true);
        var second = row("second", true);
        var importedRow = row("second", false);
        var imported = Scope.imported("ssh-config", "gateway");
        var position = new DisplayPositionPreference(second.display(), second.label());
        var updated = old.withConfigurationTree(old.configurationTree()
                .withDisplayPositionPreferences(List.of(position))
                .withDisplayAppearanceProfiles(Scope.application(), List.of(first, second))
                .withDisplayAppearanceProfiles(imported, List.of(importedRow)));
        var restored = mapper.readValue(mapper.writeValueAsString(updated), ApplicationSettings.class);
        assertThat(restored.configurationTree().displayAppearanceProfiles(Scope.application())).containsExactly(first, second);
        assertThat(restored.configurationTree().overlay("ssh-config", "gateway").orElseThrow().displayAppearances())
                .containsExactly(importedRow);
        assertThat(restored.configurationTree().displayPositionPreferences()).containsExactly(position);
        assertThatThrownBy(() -> restored.configurationTree().withDisplayAppearanceProfiles(Scope.application(), List.of(first, first)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void preservesExplicitNoTintAndFontFace() {
        var base = new TerminalPreferences("Monospaced", 16, TerminalThemeName.LIGHT, CursorStyle.BAR,
                FontRenderingMode.NORMAL, 50, PastePolicy.REJECT_MULTILINE, null, 0, "#ff0000", 50,
                "vt-xterm", 23, "Monospaced Bold");
        var snapshot = DisplayAppearanceSnapshot.capture(TerminalPreferences.defaults(), false);
        var applied = snapshot.applyTo(base);
        assertThat(applied.tintColor()).isNull();
        assertThat(applied.fontFace()).isNull();
        assertThat(applied.padding()).isEqualTo(23);
        assertThat(applied.pastePolicy()).isEqualTo(base.pastePolicy());
        assertThat(applied.shellTimeout()).isEqualTo(base.shellTimeout());
        assertThat(DisplayAppearanceSnapshot.capture(TerminalPreferences.defaults(), true).applyTo(base).padding()).isEqualTo(4);
    }

    @Test
    void retainsSnapshotsThroughUnrelatedEdits() {
        var group = new GroupIdentity("internal", "branch");
        var root = new GroupIdentity("internal", "root");
        var profile = new EffectiveConnectionExplanation.ProfileIdentity("internal", "gateway");
        var connection = new SavedServerProfile("gateway", "Gateway", "example.test", 22, "operator",
                SavedServerAuthentication.PASSWORD, "", "", InheritableTerminalPreferences.empty());
        var row = row("external", false);
        var applicationRow = row("external", true);
        var tree = GroupEdits.addProfile(GroupEdits.create(ConfigurationTree.defaults(), root, group.groupId(), "Branch"),
                group, connection)
                .withDisplayAppearanceProfiles(Scope.application(), List.of(applicationRow))
                .withDisplayAppearanceProfiles(Scope.group(group), List.of(row))
                .withDisplayAppearanceProfiles(Scope.connection(profile), List.of(row));
        var edited = GroupEdits.replaceProfile(tree, profile, connection, connection)
                .withOrganization(OrganizationSettings.empty());
        var moved = GroupEdits.remove(edited, group, root);
        assertThat(moved.displayAppearanceProfiles(Scope.group(group))).isEmpty();
        assertThat(moved.displayAppearanceProfiles(Scope.connection(profile))).containsExactly(row);
        assertThat(GroupEdits.removeProfile(moved, profile).displayAppearanceProfiles(Scope.connection(profile))).isEmpty();
        assertThat(moved.displayAppearanceProfiles(Scope.application())).containsExactly(applicationRow);
    }

    private static DisplayAppearanceProfile row(String id, boolean application) {
        return new DisplayAppearanceProfile(new DisplayAppearanceProfile.DisplayId(id), id,
                DisplayAppearanceSnapshot.capture(TerminalPreferences.defaults(), application));
    }
}
