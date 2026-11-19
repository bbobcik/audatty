package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/** Builds tree edit candidates for writable sources while keeping all existing identities stable. */
public final class GroupEdits {
    private GroupEdits() { }

    public static ConfigurationTree create(ConfigurationTree tree, GroupIdentity parent, String newId, String name) {
        var source = editableSource(tree, parent);
        var root = source.rootGroup();
        var destination = writableGroup(root, parent.groupId());
        if (matchingGroups(root, newId).size() > 0) {
            throw new IllegalArgumentException("A group with this ID already exists.");
        }
        var created = new ConnectionGroup(newId, checkedName(name), null, List.of(), List.of());
        return withRoot(tree, source, rewrite(root, destination,
                group -> append(group, List.of(created), List.of())));
    }

    public static ConfigurationTree rename(ConfigurationTree tree, GroupIdentity target, String name) {
        var source = editableSource(tree, target);
        var root = source.rootGroup();
        var group = editableGroup(root, target);
        var label = checkedName(name);
        return withRoot(tree, source, rewrite(root, group,
                original -> copy(original, label, original.groups(), original.servers())));
    }

    public static ConfigurationTree move(ConfigurationTree tree, GroupIdentity target, GroupIdentity destination) {
        var source = editableSource(tree, target);
        var root = source.rootGroup();
        var group = editableGroup(root, target);
        var parent = reparentDestination(source, group, destination);
        var detached = rewrite(root, group, unused -> null);
        // Detaching can rebuild an ancestor of the moved group, including the destination itself.
        var newParent = uniqueGroup(detached, parent.id());
        return withRoot(tree, source, rewrite(detached, newParent,
                current -> append(current, List.of(group), List.of())));
    }

    public static ConfigurationTree moveProfile(ConfigurationTree tree, ProfileIdentity profile, GroupIdentity destination) {
        if (destination == null || !destination.sourceId().equals(profile.sourceId())) {
            throw new IllegalArgumentException("Choose a destination in the same local source.");
        }
        var source = editableSource(tree, destination);
        var root = source.rootGroup();
        var newParent = writableGroup(root, destination.groupId());
        var matches = new ArrayList<LocatedProfile>();
        findProfiles(root, profile.profileId(), matches);
        if (matches.size() != 1) {
            throw new IllegalArgumentException("The selected profile is missing or ambiguous. Select it again.");
        }
        var located = matches.getFirst();
        if (located.parent().sourceType() != ConfigurationSourceType.INTERNAL) {
            throw new IllegalArgumentException("Choose a saved profile in a local group.");
        }
        if (located.parent() == newParent) {
            return tree;
        }
        var detached = rewrite(root, located.parent(), parent -> copy(parent, parent.name(), parent.groups(),
                parent.servers().stream().filter(server -> server != located.profile()).toList()));
        return withRoot(tree, source, rewrite(detached, uniqueGroup(detached, newParent.id()),
                parent -> append(parent, List.of(), List.of(located.profile()))));
    }

    public static ConfigurationTree addProfile(ConfigurationTree tree, GroupIdentity destination, SavedServerProfile profile) {
        var source = editableSource(tree, destination);
        var root = source.rootGroup();
        var parent = writableGroup(root, destination.groupId());
        var matches = new ArrayList<LocatedProfile>();
        findProfiles(root, profile.id(), matches);
        if (!matches.isEmpty()) throw new IllegalArgumentException("A profile with this ID already exists.");
        return withRoot(tree, source, rewrite(root, parent, group -> append(group, List.of(), List.of(profile))));
    }

    public static ConfigurationTree removeProfile(ConfigurationTree tree, ProfileIdentity profile) {
        var source = editableSource(tree, profile.sourceId());
        var root = source.rootGroup();
        var matches = new ArrayList<LocatedProfile>();
        findProfiles(root, profile.profileId(), matches);
        if (matches.size() != 1 || matches.getFirst().parent().sourceType() != ConfigurationSourceType.INTERNAL) {
            throw new IllegalArgumentException("The selected local profile is missing or ambiguous. Select it again.");
        }
        var located = matches.getFirst();
        var updated = rewrite(root, located.parent(), parent -> copy(parent, parent.name(), parent.groups(),
                parent.servers().stream().filter(server -> server != located.profile()).toList()));
        return withRoot(tree, source, updated).withOrganization(tree.organization().withoutProfileMemberships(profile))
                .withoutInputSequences(ScopedInputSequences.Scope.connection(profile))
                .withoutSnippetVariables(ScopedInputSequences.Scope.connection(profile))
                .withDisplayAppearanceProfiles(DisplayAppearanceProfile.Scope.connection(profile), List.of());
    }

    public static ConfigurationTree replaceProfile(ConfigurationTree tree, ProfileIdentity identity,
                                                   SavedServerProfile expected, SavedServerProfile candidate) {
        var source = editableSource(tree, identity.sourceId());
        var root = source.rootGroup();
        var matches = new ArrayList<LocatedProfile>();
        findProfiles(root, identity.profileId(), matches);
        if (matches.size() != 1 || !matches.getFirst().profile().equals(expected)
                || !candidate.id().equals(identity.profileId())
                || matches.getFirst().parent().sourceType() != ConfigurationSourceType.INTERNAL) {
            throw new IllegalArgumentException("The selected local profile changed. Reopen its editor.");
        }
        var located = matches.getFirst();
        return withRoot(tree, source, rewrite(root, located.parent(), parent -> copy(parent, parent.name(),
                parent.groups(), parent.servers().stream().map(profile -> profile == located.profile() ? candidate : profile).toList())));
    }

    public static ConfigurationTree replaceGroupSettings(ConfigurationTree tree, GroupIdentity identity,
                                                         String name, InheritableAuthenticationSettings authentication,
                                                         InheritableTerminalPreferences terminal) {
        var source = editableSource(tree, identity);
        var root = source.rootGroup();
        var group = writableGroup(root, identity.groupId());
        var label = checkedName(name);
        return withRoot(tree, source, rewrite(root, group, current -> new ConnectionGroup(current.id(), label,
                terminal, authentication, current.groups(), current.servers(), current.sourceType())));
    }

    /** Removes a group and reparents its direct content to the explicitly reviewed destination. */
    public static ConfigurationTree remove(ConfigurationTree tree, GroupIdentity target, GroupIdentity destination) {
        var source = editableSource(tree, target);
        var root = source.rootGroup();
        var group = editableGroup(root, target);
        if (destination == null && (!group.groups().isEmpty() || !group.servers().isEmpty())) {
            throw new IllegalArgumentException("Choose a destination for the child groups and profiles.");
        }
        var detached = rewrite(root, group, unused -> null);
        if (destination != null) {
            var parent = reparentDestination(source, group, destination);
            var newParent = uniqueGroup(detached, parent.id());
            detached = rewrite(detached, newParent, current -> append(current, group.groups(), group.servers()));
        }
        return withRoot(tree, source, detached).withOrganization(tree.organization().withoutGroupMemberships(target))
                .withoutInputSequences(ScopedInputSequences.Scope.group(target))
                .withoutSnippetVariables(ScopedInputSequences.Scope.group(target))
                .withDisplayAppearanceProfiles(DisplayAppearanceProfile.Scope.group(target), List.of());
    }

    private static ConnectionGroup reparentDestination(
            ConfigurationSourceSettings source, ConnectionGroup group, GroupIdentity destination
    ) {
        if (destination == null || !source.id().equals(destination.sourceId())) {
            throw new IllegalArgumentException("Choose a destination in the same local source.");
        }
        var parent = writableGroup(source.rootGroup(), destination.groupId());
        if (!matchingGroups(group, parent.id()).isEmpty()) {
            throw new IllegalArgumentException("Choose a destination outside the selected group.");
        }
        return parent;
    }

    private static ConfigurationSourceSettings editableSource(ConfigurationTree tree, GroupIdentity target) {
        return editableSource(tree, target.sourceId());
    }

    private static ConfigurationSourceSettings editableSource(ConfigurationTree tree, String sourceId) {
        var matching = tree.sources().stream().filter(source -> source.id().equals(sourceId)).toList();
        if (matching.size() != 1) {
            throw new IllegalArgumentException("The selected source is missing or ambiguous. Select it again.");
        }
        var source = matching.getFirst();
        if (!source.enabled() || source.type() != ConfigurationSourceType.INTERNAL) {
            throw new IllegalArgumentException("Choose a group in an enabled local source.");
        }
        return source;
    }

    private static ConnectionGroup editableGroup(ConnectionGroup root, GroupIdentity target) {
        var group = writableGroup(root, target.groupId());
        if (group == root) {
            throw new IllegalArgumentException("Choose a group below the source root.");
        }
        return group;
    }

    private static ConnectionGroup writableGroup(ConnectionGroup root, String id) {
        var group = uniqueGroup(root, id);
        if (group.sourceType() != ConfigurationSourceType.INTERNAL) {
            throw new IllegalArgumentException("Choose a local group.");
        }
        return group;
    }

    private static ConnectionGroup uniqueGroup(ConnectionGroup root, String id) {
        var matches = matchingGroups(root, id);
        if (matches.size() != 1) {
            throw new IllegalArgumentException("The selected group is missing or ambiguous. Select it again.");
        }
        return matches.getFirst();
    }

    private static List<ConnectionGroup> matchingGroups(ConnectionGroup root, String id) {
        var matches = new ArrayList<ConnectionGroup>();
        findGroups(root, id, matches);
        return matches;
    }

    private static void findGroups(ConnectionGroup group, String id, List<ConnectionGroup> matches) {
        if (group.id().equals(id)) {
            matches.add(group);
        }
        for (ConnectionGroup child : group.groups()) {
            findGroups(child, id, matches);
        }
    }

    private static void findProfiles(ConnectionGroup group, String id, List<LocatedProfile> matches) {
        for (SavedServerProfile profile : group.servers()) {
            if (profile.id().equals(id)) {
                matches.add(new LocatedProfile(group, profile));
            }
        }
        for (ConnectionGroup child : group.groups()) {
            findProfiles(child, id, matches);
        }
    }

    private record LocatedProfile(ConnectionGroup parent, SavedServerProfile profile) { }

    private static ConfigurationTree withRoot(ConfigurationTree tree, ConfigurationSourceSettings source, ConnectionGroup root) {
        var updated = new ConfigurationSourceSettings(source.id(), source.name(), source.type(), source.enabled(), root);
        return tree.withSources(tree.sources().stream().map(existing -> existing == source ? updated : existing).toList());
    }

    private static ConnectionGroup rewrite(ConnectionGroup group, ConnectionGroup target, UnaryOperator<ConnectionGroup> edit) {
        if (group == target) {
            return edit.apply(group);
        }
        var children = new ArrayList<ConnectionGroup>();
        boolean changed = false;
        for (ConnectionGroup child : group.groups()) {
            var updated = rewrite(child, target, edit);
            changed |= updated != child;
            if (updated != null) {
                children.add(updated);
            }
        }
        return changed ? copy(group, group.name(), children, group.servers()) : group;
    }

    private static ConnectionGroup append(ConnectionGroup group, List<ConnectionGroup> groups, List<SavedServerProfile> profiles) {
        var children = new ArrayList<>(group.groups());
        children.addAll(groups);
        var servers = new ArrayList<>(group.servers());
        servers.addAll(profiles);
        return copy(group, group.name(), children, servers);
    }

    private static ConnectionGroup copy(
            ConnectionGroup group, String name, List<ConnectionGroup> children, List<SavedServerProfile> profiles
    ) {
        return new ConnectionGroup(group.id(), name, group.terminalPreferences(), group.authenticationSettings(),
                children, profiles, group.sourceType());
    }

    private static String checkedName(String name) {
        if (name == null || name.isBlank() || name.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Enter a group name without control characters.");
        }
        return name.strip();
    }
}
