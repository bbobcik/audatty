package cz.auderis.audatty.settings;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static cz.auderis.audatty.settings.ScopedInputSequences.Scope;
import static cz.auderis.audatty.settings.ScopedSnippetVariables.Origin;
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
        assertThat(resolved.get("key")).isEqualTo(saved("", Scope.connection(profile)));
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
                .containsEntry("group", saved("child", Scope.group(child)))
                .containsEntry("tag", saved("a", Scope.tag("tag-a")))
                .containsEntry("available", saved("yes", Scope.tag("tag-inherited")));
    }

    /** Sources from the strongest to the weakest. */
    private enum Source { CONNECTION, GROUP, TAG, DOTENV, PLATFORM, APPLICATION }

    @ParameterizedTest
    @EnumSource(Source.class)
    void prefersEachSourceToTheOnesBelowIt(Source strongest) {
        var profile = new EffectiveConnectionExplanation.ProfileIdentity("source", "profile");
        var group = new GroupIdentity("source", "group");
        String name = "platform_ssh_unit";
        var organization = OrganizationSettings.empty().withTag(new TagDefinition("tag", "Servers", null, null,
                        strongest.compareTo(Source.PLATFORM) <= 0 ? new TagPlatform("debian", "12") : null))
                .editMemberships("tag", Set.of(profile), Set.of(), true, profile::equals, ignored -> false);
        var variables = ScopedSnippetVariables.empty().with(Scope.application(), Map.of(name, "APPLICATION"));
        if (strongest.compareTo(Source.TAG) <= 0) variables = variables.with(Scope.tag("tag"), Map.of(name, "TAG"));
        if (strongest.compareTo(Source.GROUP) <= 0) variables = variables.with(Scope.group(group), Map.of(name, "GROUP"));
        if (strongest == Source.CONNECTION) variables = variables.with(Scope.connection(profile), Map.of(name, "CONNECTION"));
        Map<String, String> dotenv = strongest.compareTo(Source.DOTENV) <= 0 ? Map.of(name, "DOTENV") : Map.of();

        var effective = variables.resolve(profile, List.of(group), organization, null, dotenv).get(name);

        assertThat(effective).isEqualTo(switch (strongest) {
            case CONNECTION -> saved("CONNECTION", Scope.connection(profile));
            case GROUP -> saved("GROUP", Scope.group(group));
            case TAG -> saved("TAG", Scope.tag("tag"));
            case DOTENV -> new ScopedSnippetVariables.Effective("DOTENV", Origin.DOTENV, null);
            case PLATFORM -> new ScopedSnippetVariables.Effective("ssh", Origin.PLATFORM, null);
            case APPLICATION -> saved("APPLICATION", Scope.application());
        });
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NONE", textBlock = """
            # case,     variable,               value,  origin
            saved,      platform_ssh_unit,      '',     SCOPE
            saved,      platform_firewall_unit, custom, SCOPE
            saved,      platform_pkg,           apt-get, PLATFORM
            imported,   platform_ssh_unit,      '',     SCOPE
            imported,   platform_pkg,           apt-get, PLATFORM
            temporary,  platform_ssh_unit,      mine,   SCOPE
            temporary,  platform_pkg,           NONE,   NONE
            """)
    void letsEmptyValuesWinAndFillsOnlyTheGapsOfAPlatform(String target, String name, String value, Origin origin) {
        var profile = new EffectiveConnectionExplanation.ProfileIdentity("source", "profile");
        var organization = OrganizationSettings.empty()
                .withTag(new TagDefinition("tag", "Servers", null, null, new TagPlatform("debian", "12")))
                .editMemberships("tag", Set.of(profile), Set.of(), true, profile::equals, ignored -> false);
        var variables = ScopedSnippetVariables.empty()
                .with(Scope.application(), Map.of("platform_ssh_unit", "mine", "platform_firewall_unit", "custom"));
        Map<String, String> imported = null;
        if (target.equals("saved")) variables = variables.with(Scope.connection(profile), Map.of("platform_ssh_unit", ""));
        if (target.equals("imported")) imported = Map.of("platform_ssh_unit", "");

        var effective = variables.resolve(target.equals("temporary") ? null : profile, List.of(), organization, imported,
                Map.of()).get(name);

        assertThat(effective == null ? null : effective.value()).isEqualTo(value);
        assertThat(effective == null ? null : effective.origin()).isEqualTo(origin);
    }

    private static ScopedSnippetVariables.Effective saved(String value, Scope scope) {
        return new ScopedSnippetVariables.Effective(value, Origin.SCOPE, scope);
    }
}
