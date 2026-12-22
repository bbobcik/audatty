package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.OrganizationSettings.GroupMembership;
import cz.auderis.audatty.settings.OrganizationSettings.ProfileMembership;
import cz.auderis.audatty.settings.PlatformChoice.Status;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class PlatformChoiceTest {
    private static final ProfileIdentity PROFILE = new ProfileIdentity("internal", "server");
    private static final GroupIdentity FAR = new GroupIdentity("internal", "far");
    private static final GroupIdentity CLOSE = new GroupIdentity("internal", "close");

    private enum Place { PROFILE, CLOSE_GROUP, FAR_GROUP, NOWHERE }

    /** A tag for one case, identified by its name; {@code parent} names another tag of the case. */
    private record Tag(String name, TagPlatform platform, Place place, String parent) {}

    private static Stream<Arguments> choices() {
        var debian = new TagPlatform("debian", null);
        var debian12 = new TagPlatform("debian", "12");
        var ubuntu = new TagPlatform("ubuntu", null);
        var ubuntu24 = new TagPlatform("ubuntu", "24.04");
        var rhel = new TagPlatform("rhel", null);
        var rhel8 = new TagPlatform("rhel", "8");
        var rhel9 = new TagPlatform("rhel", "9");
        var suse = new TagPlatform("suse", null);
        var alpine = new TagPlatform("alpine", null);
        var unknown = new TagPlatform("gentoo", null);
        var badVersion = new TagPlatform("debian", "bookworm");
        return Stream.of(
                resolvesTo("no tags", null, Set.of()),
                resolvesTo("only tags without a platform", null, Set.of(), tag("web", null, Place.PROFILE)),
                resolvesTo("a platform on no matching tag", null, Set.of(), tag("debian", debian, Place.NOWHERE)),
                resolvesTo("the profile before a group", debian, Set.of("debian"),
                        tag("debian", debian, Place.PROFILE), tag("rhel", rhel, Place.CLOSE_GROUP)),
                resolvesTo("the closer group before a farther one", alpine, Set.of("alpine"),
                        tag("suse", suse, Place.FAR_GROUP), tag("alpine", alpine, Place.CLOSE_GROUP)),
                resolvesTo("a farther tag when the closer one has no platform", suse, Set.of("suse"),
                        tag("web", null, Place.PROFILE), tag("suse", suse, Place.FAR_GROUP)),
                resolvesTo("the parent of a tag without a platform", ubuntu, Set.of("ubuntu"),
                        new Tag("web", null, Place.PROFILE, "ubuntu"), tag("ubuntu", ubuntu, Place.NOWHERE)),
                resolvesTo("the parent of a connection tag before the closest group", debian, Set.of("debian"),
                        new Tag("web", null, Place.PROFILE, "debian"), tag("debian", debian, Place.NOWHERE),
                        tag("rhel", rhel, Place.CLOSE_GROUP)),
                resolvesTo("a grandparent of a connection tag before the closest group", debian, Set.of("debian"),
                        new Tag("web", null, Place.PROFILE, "servers"), new Tag("servers", null, Place.NOWHERE, "debian"),
                        tag("debian", debian, Place.NOWHERE), tag("rhel", rhel, Place.CLOSE_GROUP)),
                resolvesTo("the parent of a closer group's tag before a farther group", debian, Set.of("debian"),
                        new Tag("web", null, Place.CLOSE_GROUP, "debian"), tag("debian", debian, Place.NOWHERE),
                        tag("rhel", rhel, Place.FAR_GROUP)),
                resolvesTo("a connection tag before the parent of another", alpine, Set.of("alpine"),
                        new Tag("web", null, Place.PROFILE, "debian"), tag("debian", debian, Place.NOWHERE),
                        tag("alpine", alpine, Place.PROFILE)),
                resolvesTo("a tag before its parent", debian, Set.of("debian"),
                        new Tag("debian", debian, Place.PROFILE, "rhel"), tag("rhel", rhel, Place.NOWHERE)),
                resolvesTo("Ubuntu before Debian", ubuntu, Set.of("ubuntu"),
                        tag("debian", debian12, Place.PROFILE), tag("ubuntu", ubuntu, Place.PROFILE)),
                resolvesTo("a version before none", rhel9, Set.of("new"),
                        tag("old", rhel, Place.CLOSE_GROUP), tag("new", rhel9, Place.CLOSE_GROUP)),
                resolvesTo("a version before none with Debian beside", ubuntu24, Set.of("lts"),
                        tag("debian", debian, Place.PROFILE), tag("ubuntu", ubuntu, Place.PROFILE),
                        tag("lts", ubuntu24, Place.PROFILE)),
                resolvesTo("two tags with the same platform", rhel9, Set.of("web", "database"),
                        tag("web", rhel9, Place.PROFILE), tag("database", rhel9, Place.PROFILE)),
                arguments("two versions", tags(tag("eight", rhel8, Place.PROFILE), tag("nine", rhel9, Place.PROFILE)),
                        Status.AMBIGUOUS, null, Set.of("eight", "nine")),
                arguments("two platforms", tags(tag("debian", debian, Place.PROFILE), tag("alpine", alpine, Place.PROFILE)),
                        Status.AMBIGUOUS, null, Set.of("debian", "alpine")),
                arguments("a third platform beside Debian and Ubuntu", tags(tag("debian", debian, Place.PROFILE),
                        tag("ubuntu", ubuntu, Place.PROFILE), tag("rhel", rhel, Place.PROFILE)),
                        Status.AMBIGUOUS, null, Set.of("ubuntu", "rhel")),
                arguments("an unknown platform before a farther one", tags(tag("other", unknown, Place.PROFILE),
                        tag("debian", debian, Place.CLOSE_GROUP)), Status.UNRECOGNIZED, unknown, Set.of("other")),
                arguments("a malformed version beside a usable tag", tags(tag("broken", badVersion, Place.PROFILE),
                        tag("debian", debian, Place.PROFILE)), Status.UNRECOGNIZED, badVersion, Set.of("broken")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("choices")
    void choosesByRankWhateverTheTagIdentifiers(String description, List<Tag> tags, Status status, TagPlatform platform,
                                               Set<String> names) {
        for (boolean reversed : new boolean[] {false, true}) {
            var ids = ids(tags, reversed);

            var choice = organization(tags, ids).platform(PROFILE, List.of(FAR, CLOSE));

            assertThat(choice.status()).isEqualTo(status);
            assertThat(choice.platform()).isEqualTo(platform);
            assertThat(choice.tagIds()).containsExactlyInAnyOrderElementsOf(names.stream().map(ids::get).toList());
            assertThat(choice.values()).isEqualTo(status == Status.RESOLVED ? PlatformCatalog.values(platform) : Map.of());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void suppliesNoPlatformWithoutASavedProfile(boolean tagged) {
        var tags = tagged ? tags(tag("debian", new TagPlatform("debian", null), Place.CLOSE_GROUP)) : List.<Tag>of();

        var choice = organization(tags, ids(tags, false)).platform(null, List.of(FAR, CLOSE));

        assertThat(choice.status()).isEqualTo(Status.NONE);
        assertThat(choice.values()).isEmpty();
    }

    private static Tag tag(String name, TagPlatform platform, Place place) {
        return new Tag(name, platform, place, null);
    }

    private static List<Tag> tags(Tag... tags) {
        return List.of(tags);
    }

    private static Arguments resolvesTo(String description, TagPlatform platform, Set<String> names, Tag... tags) {
        return arguments(description, tags(tags), platform == null ? Status.NONE : Status.RESOLVED, platform, names);
    }

    private static Map<String, String> ids(List<Tag> tags, boolean reversed) {
        var ids = new java.util.HashMap<String, String>();
        for (int i = 0; i < tags.size(); i++) ids.put(tags.get(i).name(), "tag-" + (reversed ? tags.size() - i : i));
        return ids;
    }

    private static OrganizationSettings organization(List<Tag> tags, Map<String, String> ids) {
        var definitions = new ArrayList<TagDefinition>();
        var direct = new ArrayList<ProfileMembership>();
        var grouped = new ArrayList<GroupMembership>();
        var parents = new java.util.HashMap<String, String>();
        for (var tag : tags) {
            String id = ids.get(tag.name());
            definitions.add(new TagDefinition(id, tag.name(), null, null, tag.platform()));
            if (tag.parent() != null) parents.put(id, ids.get(tag.parent()));
            switch (tag.place()) {
                case PROFILE -> direct.add(new ProfileMembership(PROFILE, id));
                case CLOSE_GROUP -> grouped.add(new GroupMembership(CLOSE, id));
                case FAR_GROUP -> grouped.add(new GroupMembership(FAR, id));
                case NOWHERE -> {}
            }
        }
        return new OrganizationSettings(definitions, direct, grouped)
                .withViews(new ViewOrganization(List.of(), Set.of(), parents, List.of()));
    }
}
