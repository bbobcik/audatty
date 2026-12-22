package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.OrganizationSettings.EffectiveMembership;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class OrganizationSettingsTest {
    private static final TagDefinition TAG = new TagDefinition("tag-1", "Operations", "blue");
    private static final ProfileIdentity LOCAL = new ProfileIdentity("internal", "Build");
    private static final ProfileIdentity IMPORTED = new ProfileIdentity("ssh-config", "Build");
    private static final GroupIdentity PARENT = new GroupIdentity("internal", "parent");
    private static final GroupIdentity CHILD = new GroupIdentity("internal", "child");

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void bulkEditsAddressProfilesAndGroupsBySource(boolean assigned) {
        var empty = OrganizationSettings.empty().withTag(TAG);
        Set<ProfileIdentity> profiles = Set.of(LOCAL, IMPORTED);
        Set<GroupIdentity> groups = Set.of(PARENT, new GroupIdentity("ssh-config", "parent"));
        var before = assigned ? empty : empty.editMemberships(TAG.id(), profiles, groups, true, profiles::contains, groups::contains);

        var updated = before.editMemberships(TAG.id(), profiles, groups, assigned, profiles::contains, groups::contains);

        Set<String> tags = assigned ? Set.of(TAG.id()) : Set.of();
        var index = updated.membershipIndex();
        profiles.forEach(profile -> assertThat(index.profileTags(profile)).isEqualTo(tags));
        groups.forEach(group -> assertThat(index.groupTags(group)).isEqualTo(tags));
        assertThat(index.profileTags(new ProfileIdentity("ssh-config", "build"))).isEmpty();
        assertThat(before.membershipIndex().profileTags(LOCAL)).isNotEqualTo(tags);
    }

    @ParameterizedTest
    @CsvSource({"true, false", "false, true", "false, false"})
    void rejectsWholeBatchWhenAnyTargetIsIneligible(boolean profileEligible, boolean groupEligible) {
        var before = OrganizationSettings.empty().withTag(TAG);

        assertThatIllegalArgumentException().isThrownBy(() -> before.editMemberships(
                TAG.id(), Set.of(LOCAL, IMPORTED), Set.of(PARENT), true,
                profile -> profile.equals(LOCAL) || profileEligible, group -> groupEligible));
        assertThat(before.profileMemberships()).isEmpty();
        assertThat(before.groupMemberships()).isEmpty();
    }

    @Test
    void reportsDirectAndAllInheritedOriginsWithoutRepeatingATag() {
        var withMemberships = OrganizationSettings.empty().withTag(TAG).editMemberships(
                TAG.id(), Set.of(LOCAL), Set.of(PARENT, CHILD), true, LOCAL::equals, group -> true);

        var renamed = withMemberships.withTag(new TagDefinition(TAG.id(), "Operations team", null));

        assertThat(renamed.membershipIndex().effectiveProfileTags(LOCAL, List.of(PARENT, CHILD)))
                .containsExactly(new EffectiveMembership(TAG.id(), true, List.of(PARENT, CHILD)));
        assertThat(renamed.membershipIndex().effectiveProfileTags(IMPORTED, List.of(PARENT, CHILD))).isEmpty();
        assertThat(renamed.withoutTag(TAG.id())).isEqualTo(OrganizationSettings.empty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"presentation", "notifications", "platform"})
    void changingOnePartOfATagKeepsTheOthers(String part) {
        var policy = SessionAttentionSettings.DEFAULTS;
        var platform = new TagPlatform("debian", "12");
        var before = new TagDefinition("tag-1", "Operations", "blue", policy, platform);

        var changed = switch (part) {
            case "presentation" -> before.withPresentation("Operators", null);
            case "notifications" -> before.withNotifications(null);
            default -> before.withPlatform(null);
        };

        assertThat(changed).isEqualTo(switch (part) {
            case "presentation" -> new TagDefinition("tag-1", "Operators", null, policy, platform);
            case "notifications" -> new TagDefinition("tag-1", "Operations", "blue", null, platform);
            default -> new TagDefinition("tag-1", "Operations", "blue", policy, null);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"Operations", "operations", "  OPERATIONS  "})
    void rejectsDuplicateTagLabels(String label) {
        var before = OrganizationSettings.empty().withTag(TAG);

        assertThatIllegalArgumentException().isThrownBy(() -> before.withTag(new TagDefinition("new-id", label, null)));
    }
}
