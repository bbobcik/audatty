package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Settings metadata for input sequences and their scope resolution. */
public record ScopedInputSequences(List<Layer> layers) {
    public enum Kind { APPLICATION, GROUP, TAG, CONNECTION }

    public record Scope(Kind kind, String source, String id) {
        public Scope {
            Objects.requireNonNull(kind);
            source = Objects.requireNonNullElse(source, "");
            id = Objects.requireNonNullElse(id, "");
            boolean valid = switch (kind) {
                case APPLICATION -> source.isEmpty() && id.isEmpty();
                case TAG -> source.isEmpty() && !id.isBlank();
                case GROUP, CONNECTION -> !source.isBlank() && !id.isBlank();
            };
            if (!valid) throw new IllegalArgumentException("Invalid input sequence scope.");
        }

        public static Scope application() { return new Scope(Kind.APPLICATION, "", ""); }
        public static Scope group(GroupIdentity group) { return new Scope(Kind.GROUP, group.sourceId(), group.groupId()); }
        public static Scope tag(String id) { return new Scope(Kind.TAG, "", id); }
        public static Scope connection(ProfileIdentity profile) {
            return new Scope(Kind.CONNECTION, profile.sourceId(), profile.profileId());
        }
    }

    public record Entry(String id, String name, String text, String vaultId) {
        public Entry {
            if (id == null || id.isBlank()) throw new IllegalArgumentException("The input sequence requires an ID.");
            name = Objects.requireNonNullElse(name, "").strip();
            if (name.isEmpty()) throw new IllegalArgumentException("Enter a name for the input sequence.");
            if (vaultId == null) text = Objects.requireNonNullElse(text, "");
            else if (vaultId.isBlank() || text != null) {
                throw new IllegalArgumentException("Sensitive sequences require a vault reference without a text value.");
            }
        }

        public static Entry normal(String id, String name, String text) { return new Entry(id, name, text, null); }
        public static Entry sensitive(String id, String name, String vaultId) { return new Entry(id, name, null, vaultId); }
        public boolean sensitive() { return vaultId != null; }
        @Override public String toString() { return name; }
    }

    public record Layer(Scope scope, List<Entry> entries) {
        public Layer {
            Objects.requireNonNull(scope);
            entries = validateEntries(entries);
        }
    }

    public record Effective(Scope scope, Entry entry) {}

    public ScopedInputSequences {
        layers = layers == null ? List.of() : List.copyOf(layers);
        var scopes = new HashSet<Scope>();
        for (var layer : layers) {
            if (!scopes.add(layer.scope())) throw new IllegalArgumentException("An input sequence scope appears twice.");
        }
    }

    public static ScopedInputSequences empty() { return new ScopedInputSequences(List.of()); }

    static List<Entry> validateEntries(List<Entry> entries) {
        var result = entries == null ? List.<Entry>of() : List.copyOf(entries);
        var names = new HashSet<String>();
        var ids = new HashSet<String>();
        for (var entry : result) {
            if (!names.add(nameKey(entry.name())) || !ids.add(entry.id())) {
                throw new IllegalArgumentException("Choose a distinct input sequence name within this scope.");
            }
        }
        return result;
    }

    public static String nameKey(String name) {
        return name.strip().toLowerCase(Locale.ROOT);
    }

    public List<Entry> entries(Scope scope) {
        return layers.stream().filter(layer -> layer.scope().equals(scope)).findFirst().map(Layer::entries).orElse(List.of());
    }

    public ScopedInputSequences with(Scope scope, List<Entry> entries) {
        var updated = new ArrayList<>(layers);
        updated.removeIf(layer -> layer.scope().equals(scope));
        if (!entries.isEmpty()) updated.add(new Layer(scope, entries));
        return new ScopedInputSequences(updated);
    }

    public List<Effective> resolve(ProfileIdentity profile, List<GroupIdentity> rootToParent,
                                   OrganizationSettings organization, List<Entry> virtualPrivate) {
        Map<String, Effective> winning = new LinkedHashMap<>();
        if (profile != null) {
            var connection = Scope.connection(profile);
            contribute(winning, connection, virtualPrivate == null ? entries(connection) : virtualPrivate);
            for (var group : rootToParent.reversed()) {
                var scope = Scope.group(group);
                contribute(winning, scope, entries(scope));
            }
            for (String tag : rankedTags(profile, rootToParent, organization)) {
                var scope = Scope.tag(tag);
                contribute(winning, scope, entries(scope));
            }
        }
        contribute(winning, Scope.application(), entries(Scope.application()));
        return winning.values().stream().sorted(Comparator.comparing(value -> nameKey(value.entry().name()))).toList();
    }

    private static void contribute(Map<String, Effective> winning, Scope scope, List<Entry> entries) {
        entries.forEach(entry -> winning.putIfAbsent(nameKey(entry.name()), new Effective(scope, entry)));
    }

    private record TagRank(boolean direct, int distance) {
        private static final Comparator<TagRank> ORDER = Comparator.comparing(TagRank::direct).reversed()
                .thenComparingInt(TagRank::distance);
    }

    private static List<String> rankedTags(ProfileIdentity profile, List<GroupIdentity> groups, OrganizationSettings organization) {
        var candidates = new HashMap<String, TagRank>();
        var parents = organization.views().tagParents();
        for (var membership : organization.membershipIndex().effectiveProfileTags(profile, groups)) {
            int distance = membership.explicit() ? 0
                    : membership.inheritedFrom().stream().mapToInt(group -> groups.size() - groups.indexOf(group)).min().orElseThrow();
            var visited = new HashSet<String>();
            for (String tag = membership.tagId(); tag != null && visited.add(tag); tag = parents.get(tag)) {
                var rank = new TagRank(membership.explicit() && distance == 0, distance++);
                candidates.merge(tag, rank, (first, next) -> TagRank.ORDER.compare(first, next) <= 0 ? first : next);
            }
        }
        return candidates.entrySet().stream()
                .sorted(Map.Entry.<String, TagRank>comparingByValue(TagRank.ORDER).thenComparing(Map.Entry.comparingByKey()))
                .map(Map.Entry::getKey).toList();
    }

    static List<Entry> migrate(List<InputSequence> normal, List<SensitiveTextEntry> sensitive) {
        var converted = new ArrayList<Entry>();
        if (normal != null) normal.forEach(value -> converted.add(Entry.normal(value.id(), value.name(), value.text())));
        if (sensitive != null) sensitive.forEach(value -> converted.add(Entry.sensitive(value.id(), value.name(), value.id())));
        Set<String> reservedNames = new HashSet<>();
        Set<String> reservedIds = new HashSet<>();
        converted.forEach(value -> {
            reservedNames.add(nameKey(value.name()));
            reservedIds.add(value.id());
        });
        var usedNames = new HashSet<String>();
        var usedIds = new HashSet<String>();
        return converted.stream().map(value -> {
            String name = value.name();
            if (!usedNames.add(nameKey(name))) {
                for (int suffix = 2; ; suffix++) {
                    name = value.name() + " (" + suffix + ")";
                    if (!reservedNames.contains(nameKey(name)) && usedNames.add(nameKey(name))) break;
                }
            }
            String id = value.id();
            if (!usedIds.add(id)) {
                for (int suffix = 2; ; suffix++) {
                    id = value.id() + "-" + suffix;
                    if (!reservedIds.contains(id) && usedIds.add(id)) break;
                }
            }
            return new Entry(id, name, value.text(), value.vaultId());
        }).toList();
    }
}
