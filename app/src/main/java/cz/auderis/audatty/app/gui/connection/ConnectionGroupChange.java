package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ConfigurationSourceType;
import cz.auderis.audatty.settings.ConfigurationTree;
import cz.auderis.audatty.settings.ConnectionGroup;
import cz.auderis.audatty.settings.EffectiveConnectionExplainer;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.Entry;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.EffectiveConnectionSettings;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.SavedServerProfile;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/** Compares the next-open settings and provenance for a reviewed local tree change. */
public final class ConnectionGroupChange {
    private static final String PRIVATE_KEY = "ssh.auth.privateKeyFile";

    private ConnectionGroupChange() { }

    public record Destination(GroupIdentity group, String path, List<GroupIdentity> ancestors) { }

    public record Impact(ProfileIdentity profile, String profileName, String beforePath, String afterPath,
                  List<ChangedField> changes) { }

    public record ChangedField(String label, String before, String after) { }

    public static List<Destination> destinations(ConnectionGroup root) {
        return destinations("internal", root);
    }

    public static List<Destination> destinations(String sourceId, ConnectionGroup root) {
        var destinations = new ArrayList<Destination>();
        visitGroups(root, List.of(), (group, ancestors) -> destinations.add(new Destination(
                new GroupIdentity(sourceId, group.id()), pathLabel(append(ancestors, group)),
                ancestors.stream().map(parent -> new GroupIdentity(sourceId, parent.id())).toList())));
        // Offer only destinations that resolve unambiguously in this source.
        var ids = new HashSet<GroupIdentity>();
        var duplicateIds = new HashSet<GroupIdentity>();
        for (Destination destination : destinations) {
            if (!ids.add(destination.group())) {
                duplicateIds.add(destination.group());
            }
        }
        return destinations.stream().filter(destination -> !duplicateIds.contains(destination.group())).toList();
    }

    public static List<Impact> preview(ApplicationSettings before, ConfigurationTree candidate) {
        var proposed = before.withConfigurationTree(candidate);
        var oldProfiles = profiles(before.configurationTree());
        var newProfiles = profiles(candidate);
        var references = new LinkedHashSet<>(oldProfiles.keySet());
        references.addAll(newProfiles.keySet());
        var impacts = new ArrayList<Impact>();
        for (var profile : references) {
            var previous = oldProfiles.getOrDefault(profile, List.of());
            var current = newProfiles.getOrDefault(profile, List.of());
            if (sameProfilePaths(previous, current)) {
                continue;
            }
            if (previous.size() != 1 || current.size() != 1) {
                throw new IllegalArgumentException("An affected profile is missing or ambiguous. Resolve its identity before moving this group.");
            }
            var oldProfile = previous.getFirst();
            var newProfile = current.getFirst();
            impacts.add(new Impact(profile, newProfile.profile().name(), pathLabel(oldProfile.ancestors()),
                    pathLabel(newProfile.ancestors()), effectiveChanges(before, proposed, profile, oldProfile, newProfile)));
        }
        return List.copyOf(impacts);
    }

    private static boolean sameProfilePaths(List<LocatedProfile> previous, List<LocatedProfile> current) {
        if (previous.size() != current.size()) {
            return false;
        }
        for (int i = 0; i < previous.size(); i++) {
            if (!previous.get(i).sameInputs(current.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static List<ChangedField> effectiveChanges(
            ApplicationSettings before, ApplicationSettings after, ProfileIdentity profile,
            LocatedProfile previous, LocatedProfile current
    ) {
        var oldEntries = explain(before, profile, previous);
        var newEntries = explain(after, profile, current);
        String oldKey = EffectiveConnectionSettings.resolve(before, previous.ancestors(), previous.profile()).privateKeyFile();
        String newKey = EffectiveConnectionSettings.resolve(after, current.ancestors(), current.profile()).privateKeyFile();
        var changes = new ArrayList<ChangedField>();
        for (Entry entry : newEntries.values()) {
            var old = oldEntries.get(entry.id());
            boolean keyChanged = entry.id().equals(PRIVATE_KEY) && !oldKey.equals(newKey);
            if (!entry.equals(old) || keyChanged) {
                String redactedValue = keyChanged && !oldKey.isBlank() && !newKey.isBlank()
                        ? "Different configured key (path hidden)" : entry.value();
                changes.add(new ChangedField(entry.label(), describe(old, old.value()), describe(entry, redactedValue)));
            }
        }
        return List.copyOf(changes);
    }

    private static String describe(Entry entry, String value) {
        return value + " (" + entry.origin().label() + ")";
    }

    private static Map<String, Entry> explain(ApplicationSettings settings, ProfileIdentity reference, LocatedProfile profile) {
        var entries = new LinkedHashMap<String, Entry>();
        EffectiveConnectionExplainer.explain(settings, profile.ancestors(), profile.profile(), reference.sourceId(),
                null, false, List.of()).entries().forEach(entry -> entries.put(entry.id(), entry));
        return entries;
    }

    private static Map<ProfileIdentity, List<LocatedProfile>> profiles(ConfigurationTree tree) {
        var profiles = new LinkedHashMap<ProfileIdentity, List<LocatedProfile>>();
        for (var source : tree.sources()) {
            if (!source.enabled() || source.type() != ConfigurationSourceType.INTERNAL) {
                continue;
            }
            visitGroups(source.rootGroup(), List.of(), (group, ancestors) -> {
                var path = append(ancestors, group);
                for (var profile : group.servers()) {
                    var reference = new ProfileIdentity(source.id(), profile.id());
                    profiles.computeIfAbsent(reference, unused -> new ArrayList<>()).add(new LocatedProfile(profile, path));
                }
            });
        }
        return profiles;
    }

    private static void visitGroups(ConnectionGroup group, List<ConnectionGroup> ancestors,
                                    BiConsumer<ConnectionGroup, List<ConnectionGroup>> visitor) {
        visitor.accept(group, ancestors);
        if (!group.groups().isEmpty()) {
            var path = append(ancestors, group);
            group.groups().forEach(child -> visitGroups(child, path, visitor));
        }
    }

    private static String pathLabel(List<ConnectionGroup> ancestors) {
        return ancestors.stream().map(ConnectionGroup::name).collect(Collectors.joining(" / "));
    }

    private static List<ConnectionGroup> append(List<ConnectionGroup> ancestors, ConnectionGroup group) {
        var path = new ArrayList<>(ancestors);
        path.add(group);
        return path;
    }

    private record LocatedProfile(SavedServerProfile profile, List<ConnectionGroup> ancestors) {
        boolean sameInputs(LocatedProfile other) {
            if (!profile.equals(other.profile) || ancestors.size() != other.ancestors.size()) {
                return false;
            }
            for (int i = 0; i < ancestors.size(); i++) {
                var old = ancestors.get(i);
                var current = other.ancestors.get(i);
                if (!old.id().equals(current.id()) || !old.name().equals(current.name())
                        || !old.terminalPreferences().equals(current.terminalPreferences())
                        || !old.authenticationSettings().equals(current.authenticationSettings())) {
                    return false;
                }
            }
            return true;
        }
    }
}
