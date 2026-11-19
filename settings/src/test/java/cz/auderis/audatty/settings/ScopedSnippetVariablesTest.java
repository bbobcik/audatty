package cz.auderis.audatty.settings;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static cz.auderis.audatty.settings.ScopedInputSequences.Scope;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScopedSnippetVariablesTest {
    @Test
    void preservesEmptyOverrideAndLosingKeys() {
        var profile = new EffectiveConnectionExplanation.ProfileIdentity("source", "profile");
        var group = new GroupIdentity("source", "group");
        var variables = ScopedSnippetVariables.empty()
                .with(Scope.application(), Map.of("key", "global", "global", "1", "local", "old"))
                .with(Scope.group(group), Map.of("key", "group", "group", "1"))
                .with(Scope.connection(profile), Map.of("key", ""));
        var resolved = variables.resolve(profile, List.of(group), OrganizationSettings.empty(), null,
                Map.of("key", "dotenv", "local", "new"));
        assertThat(resolved.get("key")).isEqualTo(new ScopedSnippetVariables.Effective("", Scope.connection(profile)));
        assertThat(resolved.get("group").scope()).isEqualTo(Scope.group(group));
        assertThat(resolved.get("local").value()).isEqualTo("new");
        assertThat(resolved.get("global").scope()).isEqualTo(Scope.application());
        assertThat(variables.resolve(null, List.of(group), OrganizationSettings.empty(), null, Map.of()).get("key").value())
                .isEqualTo("global");
        var external = variables.resolve(profile, List.of(group), OrganizationSettings.empty(), Map.of("key", "imported"), Map.of());
        assertThat(external.get("key").value()).isEqualTo("imported");
        assertThatThrownBy(() -> variables.with(Scope.application(), Map.of("audatty_host", "override")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void preservesVariablesWhenSettingsTreeIsCopiedAndSerialized() throws Exception {
        var variables = ScopedSnippetVariables.empty().with(Scope.application(), Map.of("x", "y"));
        var tree = ConfigurationTree.defaults().withSnippetVariables(variables).withOrganization(OrganizationSettings.empty());
        assertThat(tree.snippetVariables()).isEqualTo(variables);
        assertThat(ConfigurationTree.defaults().snippetVariables()).isEqualTo(ScopedSnippetVariables.empty());
        var overlay = VirtualServerOverlay.empty("ssh", "pattern").withSnippetVariables(Map.of("x", "y"));
        assertThat(overlay.withSequenceEntries(List.of()).snippetVariables()).containsEntry("x", "y");
        var settings = ApplicationSettings.defaults().withConfigurationTree(tree.withVirtualServerOverlays(List.of(overlay)));
        var mapper = new SettingsJsonMapper().objectMapper();
        assertThat(mapper.readValue(mapper.writeValueAsString(settings), ApplicationSettings.class)).isEqualTo(settings);
    }

    @Test
    void usesNearestGroupAndRankedTagDefinitionsPerKey() {
        var profile = new EffectiveConnectionExplanation.ProfileIdentity("source", "profile");
        var parent = new GroupIdentity("source", "parent");
        var child = new GroupIdentity("source", "child");
        var organization = OrganizationSettings.empty();
        for (var id : List.of("tag-z", "tag-a", "tag-inherited")) organization = organization.withTag(new TagDefinition(id, id, null));
        for (var id : List.of("tag-z", "tag-a")) {
            organization = organization.editMemberships(id, Set.of(profile), Set.of(), true, profile::equals, ignored -> false);
        }
        organization = organization.editMemberships("tag-inherited", Set.of(), Set.of(child), true, ignored -> false, child::equals);
        var variables = ScopedSnippetVariables.empty()
                .with(Scope.group(parent), Map.of("group", "parent"))
                .with(Scope.group(child), Map.of("group", "child"))
                .with(Scope.tag("tag-z"), Map.of("tag", "z"))
                .with(Scope.tag("tag-a"), Map.of("tag", "a"))
                .with(Scope.tag("tag-inherited"), Map.of("tag", "inherited", "available", "yes"));
        assertThat(variables.resolve(profile, List.of(parent, child), organization, null, Map.of("tag", "dotenv")))
                .containsEntry("group", new ScopedSnippetVariables.Effective("child", Scope.group(child)))
                .containsEntry("tag", new ScopedSnippetVariables.Effective("a", Scope.tag("tag-a")))
                .containsEntry("available", new ScopedSnippetVariables.Effective("yes", Scope.tag("tag-inherited")));
    }
}
