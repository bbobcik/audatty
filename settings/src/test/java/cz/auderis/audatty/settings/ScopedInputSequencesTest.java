package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Set;

import static cz.auderis.audatty.settings.ScopedInputSequences.Scope;
import static org.assertj.core.api.Assertions.assertThat;

class ScopedInputSequencesTest {
    @ParameterizedTest
    @CsvSource({"true,true,connection", "false,true,child", "false,false,tag-a"})
    void resolvesNearestGroupsAndStableTagTies(boolean privateEntry, boolean groupEntry, String winner) {
        var profile = new ProfileIdentity("internal", "example");
        var parent = new GroupIdentity("internal", "parent");
        var child = new GroupIdentity("internal", "child");
        var org = OrganizationSettings.empty();
        for (String id : List.of("tag-z", "tag-a", "tag-inherited")) org = org.withTag(new TagDefinition(id, id, null));
        for (String id : List.of("tag-z", "tag-a")) {
            org = org.editMemberships(id, Set.of(profile), Set.of(), true, profile::equals, group -> false);
        }
        org = org.editMemberships("tag-inherited", Set.of(), Set.of(child), true, ignored -> false, child::equals);
        var catalog = ScopedInputSequences.empty()
                .with(Scope.application(), List.of(entry("application")))
                .with(Scope.tag("tag-z"), List.of(entry("tag-z")))
                .with(Scope.tag("tag-a"), List.of(entry("tag-a")))
                .with(Scope.tag("tag-inherited"), List.of(entry("inherited")));
        if (groupEntry) catalog = catalog.with(Scope.group(parent), List.of(entry("parent")))
                .with(Scope.group(child), List.of(entry("child")));
        if (privateEntry) catalog = catalog.with(Scope.connection(profile), List.of(entry("connection")));
        assertThat(catalog.resolve(profile, List.of(parent, child), org, null))
                .singleElement().extracting(value -> value.entry().id()).isEqualTo(winner);
    }

    @Test
    void migratesLegacyCatalogAndKeepsTheVaultReferenceAcrossJsonSaves() throws Exception {
        var mapper = new SettingsJsonMapper().objectMapper();
        var settings = mapper.readValue("""
                {"applicationName":"Audatty","lastPort":22,
                 "inputSequences":[{"id":"plain","name":"Check","text":"ls"}],
                 "sensitiveTextEntries":[{"id":"existing-vault-key","name":" check "}]}
                """, ApplicationSettings.class);
        var migrated = settings.configurationTree().inputSequenceCatalog().entries(Scope.application());
        assertThat(migrated).extracting(ScopedInputSequences.Entry::name).containsExactly("Check", "check (2)");
        assertThat(migrated.getLast().vaultId()).isEqualTo("existing-vault-key");
        assertThat(migrated.getLast().text()).isNull();
        String saved = mapper.writeValueAsString(settings);
        assertThat(saved).doesNotContain("\"inputSequences\":", "\"sensitiveTextEntries\":");
        assertThat(mapper.readValue(saved, ApplicationSettings.class).configurationTree().inputSequenceCatalog())
                .isEqualTo(settings.configurationTree().inputSequenceCatalog());
    }

    @Test
    void retiresAVaultValueOnlyWhenTheLastScopeOrOverlayReferenceIsRemoved() {
        var scope = Scope.tag("db");
        var catalog = ScopedInputSequences.empty().with(scope,
                List.of(ScopedInputSequences.Entry.sensitive("first", "Login", "shared")));
        var overlay = VirtualServerOverlay.empty("ssh-config", "db-alias").withSequenceEntries(
                List.of(ScopedInputSequences.Entry.sensitive("second", "Login", "shared")));
        var before = ConfigurationTree.defaults().withInputSequenceCatalog(catalog).withVirtualServerOverlays(List.of(overlay));
        var tagRemoved = before.withoutInputSequences(scope);
        assertThat(before.sequenceReferenceCount("shared")).isEqualTo(2);
        assertThat(before.retiredSequenceValues(tagRemoved)).isEmpty();
        assertThat(tagRemoved.sequenceReferenceCount("shared")).isEqualTo(1);
        assertThat(tagRemoved.retiredSequenceValues(tagRemoved.withVirtualServerOverlays(List.of()))).containsExactly("shared");
    }

    private static ScopedInputSequences.Entry entry(String id) {
        return ScopedInputSequences.Entry.normal(id, " CHECK ", id);
    }
}
