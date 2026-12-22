package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;

/** Personal organization stored locally, including annotations on read-only sources. */
public record OrganizationSettings(
        List<TagDefinition> tags,
        List<ProfileMembership> profileMemberships,
        List<GroupMembership> groupMemberships,
        ViewOrganization views
) {
    private static final OrganizationSettings EMPTY = new OrganizationSettings(List.of(), List.of(), List.of());
    private static final Comparator<ProfileIdentity> PROFILE_ORDER =
            Comparator.comparing(ProfileIdentity::sourceId).thenComparing(ProfileIdentity::profileId);
    private static final Comparator<GroupIdentity> GROUP_ORDER =
            Comparator.comparing(GroupIdentity::sourceId).thenComparing(GroupIdentity::groupId);

    public OrganizationSettings {
        tags = tags == null ? List.of() : List.copyOf(tags);
        profileMemberships = profileMemberships == null ? List.of() : List.copyOf(profileMemberships);
        groupMemberships = groupMemberships == null ? List.of() : List.copyOf(groupMemberships);
        views = views == null ? ViewOrganization.empty() : views;
        Set<String> ids = new HashSet<>();
        Set<String> labels = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (TagDefinition tag : tags) {
            if (!ids.add(tag.id()) || !labels.add(tag.label())) {
                throw new IllegalArgumentException("Each tag requires a distinct ID and label.");
            }
        }
        validateMemberships(profileMemberships, ProfileMembership::tagId, ids);
        validateMemberships(groupMemberships, GroupMembership::tagId, ids);
    }

    public OrganizationSettings(List<TagDefinition> tags, List<ProfileMembership> profileMemberships,
                                List<GroupMembership> groupMemberships) {
        this(tags, profileMemberships, groupMemberships, null);
    }

    public OrganizationSettings withViews(ViewOrganization updated) {
        updated.validate(tags.stream().map(TagDefinition::id).collect(java.util.stream.Collectors.toSet()));
        return new OrganizationSettings(tags, profileMemberships, groupMemberships, updated);
    }

    private record TagRank(boolean direct, int distance) {
        private static final Comparator<TagRank> ORDER = Comparator.comparing(TagRank::direct).reversed()
                .thenComparingInt(TagRank::distance);
    }

    /**
     * How one matching tag reaches a connection.
     *
     * @param distance 0 for a tag on the connection, 1 for the closest group, and so on outwards
     * @param depth 0 for the assigned tag, 1 for its parent tag, and so on upwards
     */
    private record TagPath(int distance, int depth) {
        private static final Comparator<TagPath> BY_PLACE =
                Comparator.comparingInt(TagPath::distance).thenComparingInt(TagPath::depth);
    }

    List<String> rankedProfileTags(ProfileIdentity profile, List<GroupIdentity> rootToParent) {
        return bestTagRanks(profile, rootToParent,
                path -> new TagRank(path.distance() == 0 && path.depth() == 0, path.distance() + path.depth()),
                TagRank.ORDER).entrySet().stream()
                .sorted(Map.Entry.<String, TagRank>comparingByValue(TagRank.ORDER).thenComparing(Map.Entry.comparingByKey()))
                .map(Map.Entry::getKey).toList();
    }

    /**
     * The platform of a saved connection, from the best placed matching tags that state one.
     * A tag and its parents assigned to the connection come before anything from a group, and the same holds for a closer
     * group before a farther one.
     * Unlike other tag settings, the tag ID never decides between tags of equal rank, because it is random.
     */
    public PlatformChoice platform(ProfileIdentity profile, List<GroupIdentity> rootToParent) {
        if (profile == null) return PlatformChoice.none();
        var ranks = bestTagRanks(profile, rootToParent, Function.identity(), TagPath.BY_PLACE);
        var stating = tags.stream().filter(tag -> tag.platform() != null && ranks.containsKey(tag.id())).toList();
        var best = stating.stream().map(tag -> ranks.get(tag.id())).min(TagPath.BY_PLACE);
        if (best.isEmpty()) return PlatformChoice.none();
        return PlatformChoice.among(stating.stream().filter(tag -> ranks.get(tag.id()).equals(best.get())).toList());
    }

    /** Every tag that matches the connection, with the best rank of the ways it does so. */
    private <R> Map<String, R> bestTagRanks(ProfileIdentity profile, List<GroupIdentity> rootToParent,
                                            Function<TagPath, R> rank, Comparator<R> order) {
        var candidates = new HashMap<String, R>();
        var parents = views.tagParents();
        for (var membership : membershipIndex().effectiveProfileTags(profile, rootToParent)) {
            int distance = membership.explicit() ? 0 : membership.inheritedFrom().stream()
                    .mapToInt(group -> rootToParent.size() - rootToParent.indexOf(group)).min().orElseThrow();
            var visited = new HashSet<String>();
            int depth = 0;
            for (String tag = membership.tagId(); tag != null && visited.add(tag); tag = parents.get(tag)) {
                candidates.merge(tag, rank.apply(new TagPath(distance, depth++)),
                        (first, next) -> order.compare(first, next) <= 0 ? first : next);
            }
        }
        return candidates;
    }

    public SessionAttentionSettings inheritedTagNotifications(String id, SessionAttentionSettings fallback) {
        var visited = new HashSet<String>();
        for (String parentId = views.tagParents().get(id); parentId != null && visited.add(parentId);
             parentId = views.tagParents().get(parentId)) {
            for (var tag : tags) {
                if (tag.id().equals(parentId) && tag.notifications() != null) return tag.notifications();
            }
        }
        return fallback;
    }

    private static <M> void validateMemberships(List<M> memberships, Function<M, String> tagId, Set<String> ids) {
        if (memberships.stream().anyMatch(membership -> !ids.contains(tagId.apply(membership)))) {
            throw new IllegalArgumentException("A membership references a missing tag.");
        }
        if (new HashSet<>(memberships).size() != memberships.size()) {
            throw new IllegalArgumentException("A tag membership appears more than once.");
        }
    }

    public static OrganizationSettings empty() {
        return EMPTY;
    }

    /** Adds a tag or updates its presentation by stable ID. */
    public OrganizationSettings withTag(TagDefinition tag) {
        var updated = new ArrayList<>(tags);
        for (int i = 0; i < updated.size(); i++) {
            if (updated.get(i).id().equals(tag.id())) {
                updated.set(i, tag);
                return new OrganizationSettings(updated, profileMemberships, groupMemberships, views);
            }
        }
        updated.add(tag);
        return new OrganizationSettings(updated, profileMemberships, groupMemberships, views);
    }

    public OrganizationSettings withoutTag(String tagId) {
        if (tags.stream().noneMatch(tag -> tag.id().equals(tagId))) {
            throw new IllegalArgumentException("Select an existing tag.");
        }
        if (views.tagParents().containsKey(tagId) || !views.dependencies(TagReference.Kind.TAG, tagId).isEmpty()) {
            throw new IllegalArgumentException("Repair saved references before deleting this tag.");
        }
        return new OrganizationSettings(
                tags.stream().filter(tag -> !tag.id().equals(tagId)).toList(),
                profileMemberships.stream().filter(membership -> !membership.tagId().equals(tagId)).toList(),
                groupMemberships.stream().filter(membership -> !membership.tagId().equals(tagId)).toList(), views);
    }

    /**
     * Assigns or removes explicit membership atomically.
     * Eligibility must come from the reviewed inventory and exclude missing and ambiguous addresses.
     */
    public OrganizationSettings editMemberships(
            String tagId,
            Set<ProfileIdentity> profiles,
            Set<GroupIdentity> groups,
            boolean assigned,
            Predicate<ProfileIdentity> eligibleProfile,
            Predicate<GroupIdentity> eligibleGroup
    ) {
        if (tags.stream().noneMatch(tag -> tag.id().equals(tagId))) {
            throw new IllegalArgumentException("Select an existing tag.");
        }
        if (profiles.isEmpty() && groups.isEmpty()) {
            throw new IllegalArgumentException("Select at least one profile or group.");
        }
        if (!profiles.stream().allMatch(eligibleProfile) || !groups.stream().allMatch(eligibleGroup)) {
            throw new IllegalArgumentException("A selected target is missing or ambiguous. Refresh the inventory and select it again.");
        }
        var newProfiles = new HashSet<>(profileMemberships);
        for (ProfileIdentity profile : profiles) {
            var membership = new ProfileMembership(profile, tagId);
            if (assigned) {
                newProfiles.add(membership);
            } else {
                newProfiles.remove(membership);
            }
        }
        var newGroups = new HashSet<>(groupMemberships);
        for (GroupIdentity group : groups) {
            var membership = new GroupMembership(group, tagId);
            if (assigned) {
                newGroups.add(membership);
            } else {
                newGroups.remove(membership);
            }
        }
        return withMemberships(
                newProfiles.stream().sorted(Comparator.comparing(ProfileMembership::profile, PROFILE_ORDER)
                        .thenComparing(ProfileMembership::tagId)).toList(),
                newGroups.stream().sorted(Comparator.comparing(GroupMembership::group, GROUP_ORDER)
                        .thenComparing(GroupMembership::tagId)).toList());
    }

    OrganizationSettings withoutGroupMemberships(GroupIdentity group) {
        return withMemberships(profileMemberships,
                groupMemberships.stream().filter(membership -> !membership.group().equals(group)).toList());
    }

    OrganizationSettings withoutProfileMemberships(ProfileIdentity profile) {
        return withMemberships(profileMemberships.stream().filter(member -> !member.profile().equals(profile)).toList(),
                groupMemberships);
    }

    private OrganizationSettings withMemberships(List<ProfileMembership> profiles, List<GroupMembership> groups) {
        return new OrganizationSettings(tags, profiles, groups, views);
    }

    public MembershipIndex membershipIndex() {
        return new MembershipIndex(
                index(profileMemberships, ProfileMembership::profile, ProfileMembership::tagId),
                index(groupMemberships, GroupMembership::group, GroupMembership::tagId));
    }

    private static <M, K> Map<K, Set<String>> index(List<M> memberships, Function<M, K> key, Function<M, String> tagId) {
        var index = new HashMap<K, Set<String>>();
        for (M membership : memberships) {
            index.computeIfAbsent(key.apply(membership), ignored -> new HashSet<>()).add(tagId.apply(membership));
        }
        index.replaceAll((ignored, tags) -> Set.copyOf(tags));
        return Map.copyOf(index);
    }

    public record ProfileMembership(ProfileIdentity profile, String tagId) {
        public ProfileMembership {
            if (profile == null || profile.sourceId() == null || profile.sourceId().isBlank()
                    || profile.profileId() == null || profile.profileId().isBlank()) {
                throw new IllegalArgumentException("A profile membership requires a source ID and profile ID.");
            }
        }
    }

    public record GroupMembership(GroupIdentity group, String tagId) {
        public GroupMembership {
            if (group == null) {
                throw new IllegalArgumentException("A group membership requires a group reference.");
            }
        }
    }

    public record EffectiveMembership(String tagId, boolean explicit, List<GroupIdentity> inheritedFrom) {
        public EffectiveMembership {
            inheritedFrom = List.copyOf(inheritedFrom);
        }
    }

    public static final class MembershipIndex {
        private final Map<ProfileIdentity, Set<String>> profiles;
        private final Map<GroupIdentity, Set<String>> groups;

        private MembershipIndex(Map<ProfileIdentity, Set<String>> profiles, Map<GroupIdentity, Set<String>> groups) {
            this.profiles = profiles;
            this.groups = groups;
        }

        public Set<String> profileTags(ProfileIdentity profile) {
            return profiles.getOrDefault(profile, Set.of());
        }

        public Set<String> groupTags(GroupIdentity group) {
            return groups.getOrDefault(group, Set.of());
        }

        /** Returns direct and inherited tags for an unambiguous profile and its root-to-parent group path. */
        public List<EffectiveMembership> effectiveProfileTags(ProfileIdentity profile, List<GroupIdentity> ancestorPath) {
            Set<String> direct = profileTags(profile);
            var inherited = new TreeMap<String, List<GroupIdentity>>();
            direct.forEach(tag -> inherited.put(tag, new ArrayList<>()));
            for (GroupIdentity group : ancestorPath) {
                if (group.sourceId().equals(profile.sourceId())) {
                    for (String tag : groupTags(group)) {
                        inherited.computeIfAbsent(tag, ignored -> new ArrayList<>()).add(group);
                    }
                }
            }
            return inherited.entrySet().stream()
                    .map(entry -> new EffectiveMembership(entry.getKey(), direct.contains(entry.getKey()), entry.getValue()))
                    .toList();
        }
    }
}
