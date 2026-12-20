package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.InventoryFacets;
import cz.auderis.audatty.settings.InventoryIndex;
import cz.auderis.audatty.settings.InventoryQuery;
import cz.auderis.audatty.settings.InventoryRow;
import cz.auderis.audatty.settings.TagDefinition;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreeNode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Searchable projection of the saved profiles currently published in the connection tree. */
public final class ConnectionInventory {
    private static final Comparator<Result> DISPLAY_ORDER = Comparator
            .comparing(Result::name, ConnectionInventory::compareNames)
            .thenComparing(result -> result.key().sourceId())
            .thenComparing(Result::groups, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Result::destination, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(result -> result.key().nodeId());

    static int compareNames(String left, String right) {
        int i = 0, j = 0;
        while (i < left.length() && j < right.length()) {
            char a = left.charAt(i), b = right.charAt(j);
            if (digit(a) && digit(b)) {
                int start = i, other = j;
                while (i < left.length() && digit(left.charAt(i))) i++;
                while (j < right.length() && digit(right.charAt(j))) j++;
                while (start < i - 1 && left.charAt(start) == '0') start++;
                while (other < j - 1 && right.charAt(other) == '0') other++;
                int order = Integer.compare(i - start, j - other);
                if (order == 0) order = left.substring(start, i).compareTo(right.substring(other, j));
                if (order != 0) return order;
            } else {
                int order = Character.compare(Character.toLowerCase(a), Character.toLowerCase(b));
                if (order != 0) return order;
                i++;
                j++;
            }
        }
        int order = Integer.compare(left.length() - i, right.length() - j);
        return order == 0 ? Integer.compare(left.length(), right.length()) : order;
    }

    private static boolean digit(char value) {
        return value >= '0' && value <= '9';
    }

    public record Result(ConnectionNodeKey key, String name, String destination, String provenance, String groups,
                  boolean ambiguous, Set<String> tags, List<GroupIdentity> ancestors, InventoryFacets facets,
                  List<String> inheritedTagOrigins) {
        public ProfileIdentity identity() {
            return new ProfileIdentity(key.sourceId(), key.nodeId());
        }

        public InventoryRow row() {
            return new InventoryRow(identity(), tags, facets, Set.copyOf(ancestors));
        }
    }

    private record Candidate(DefaultMutableTreeNode node, ConnectionNodeKey key) { }

    private record IndexedResult(Result result, List<String> fields) {
        IndexedResult(Result result) {
            this(result, List.of(result.name(), result.destination(), result.provenance(), result.groups(),
                    result.key().sourceId(), result.key().nodeId()).stream().map(ConnectionInventory::normalize).toList());
        }
    }

    private record RankedResult(Result result, long score) { }

    private final List<IndexedResult> profiles;
    private final InventoryIndex filters;
    private final List<Result> rows;

    private ConnectionInventory(List<IndexedResult> profiles, InventoryIndex filters) {
        this.profiles = profiles;
        this.rows = profiles.stream().map(IndexedResult::result).toList();
        this.filters = filters;
    }

    public int size() {
        return rows.size();
    }

    public static ConnectionInventory capture(DefaultMutableTreeNode root) {
        return capture(root, OrganizationSettings.empty());
    }

    public static ConnectionInventory capture(DefaultMutableTreeNode root, OrganizationSettings organization) {
        return capture(root, organization, ignored -> InventoryFacets.empty());
    }

    public static ConnectionInventory capture(DefaultMutableTreeNode root, OrganizationSettings organization,
                                       java.util.function.Function<ConnectionNodeKey, InventoryFacets> facets) {
        var candidates = candidates(root);
        var membership = organization.membershipIndex();
        var counts = new HashMap<ConnectionNodeKey, Integer>();
        candidates.forEach(candidate -> counts.merge(candidate.key(), 1, Integer::sum));
        return new ConnectionInventory(candidates.stream()
                .map(candidate -> describe(candidate, counts.get(candidate.key()) > 1, membership, facets.apply(candidate.key())))
                .sorted(DISPLAY_ORDER).map(IndexedResult::new).toList(),
                organization.views().index(organization.tags().stream().map(TagDefinition::id).collect(java.util.stream.Collectors.toSet())));
    }

    public List<Result> search(InventoryQuery query) {
        var matches = filters.filter(query);
        return search(query.text()).stream().filter(result -> matches.test(result.row())).toList();
    }

    public boolean hasUnresolvedReferences(InventoryQuery query) {
        return !filters.unresolvedReferences(query).isEmpty();
    }

    public Set<ProfileIdentity> availableProfiles() {
        return profiles.stream().map(IndexedResult::result).filter(result -> !result.ambiguous())
                .map(Result::identity).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public ConnectionInventory withFacets(java.util.function.Function<ConnectionNodeKey, InventoryFacets> facets) {
        return new ConnectionInventory(rows.stream().map(result -> {
            var updated = new Result(result.key(), result.name(), result.destination(), result.provenance(), result.groups(),
                    result.ambiguous(), result.tags(), result.ancestors(), facets.apply(result.key()), result.inheritedTagOrigins());
            return new IndexedResult(updated);
        }).toList(), filters);
    }

    public List<Result> search(String query) {
        var normalized = normalize(query.strip());
        if (normalized.isEmpty()) {
            return rows;
        }
        var terms = normalized.split("\\s+");
        return profiles.stream().map(profile -> new RankedResult(profile.result(), score(profile, normalized, terms)))
                .filter(match -> match.score() >= 0)
                .sorted(Comparator.comparingLong(RankedResult::score))
                .map(RankedResult::result).toList();
    }

    public static Optional<DefaultMutableTreeNode> resolve(DefaultMutableTreeNode root, Result selected) {
        if (selected.ambiguous()) {
            return Optional.empty();
        }
        var matches = candidates(root).stream().filter(candidate -> candidate.key().equals(selected.key())).limit(2).toList();
        if (matches.size() != 1) {
            return Optional.empty();
        }
        var current = describe(matches.getFirst(), false, null, InventoryFacets.empty());
        if (!current.name().equals(selected.name()) || !current.destination().equals(selected.destination())
                || !current.groups().equals(selected.groups())) {
            return Optional.empty();
        }
        return Optional.of(matches.getFirst().node());
    }

    private static List<Candidate> candidates(DefaultMutableTreeNode root) {
        var result = new ArrayList<Candidate>();
        var nodes = root.preorderEnumeration();
        while (nodes.hasMoreElements()) {
            var node = (DefaultMutableTreeNode) nodes.nextElement();
            if (node.getUserObject() instanceof ServerNode server && (server.persisted() || !server.sourceId().equals("internal"))) {
                result.add(new Candidate(node, ConnectionNodeKey.server(server.sourceId(), server.profile().id())));
            }
        }
        return result;
    }

    private static Result describe(Candidate candidate, boolean ambiguous, OrganizationSettings.MembershipIndex membership,
                                   InventoryFacets facets) {
        var server = (ServerNode) candidate.node().getUserObject();
        var profile = server.profile();
        var host = profile.host().contains(":") && !profile.host().startsWith("[")
                ? "[" + profile.host() + "]" : profile.host();
        var account = profile.username().isBlank() ? "" : profile.username() + "@";
        var groups = new ArrayList<String>();
        var ancestors = new ArrayList<GroupIdentity>();
        for (TreeNode item : candidate.node().getPath()) {
            if (item instanceof DefaultMutableTreeNode node && node.getUserObject() instanceof GroupNode group) {
                groups.add(group.name());
                ancestors.add(new GroupIdentity(candidate.key().sourceId(), group.id()));
            }
        }
        String source = switch (candidate.key().sourceId()) {
            case "internal" -> "Audatty";
            case "ssh-config" -> "OpenSSH startup snapshot";
            default -> candidate.key().sourceId();
        };
        if (server.inventoryTarget() != null) {
            source = switch (server.inventoryTarget().state()) {
                case FRESH -> "File inventory";
                case REFRESHING -> "File inventory · Refreshing";
                case STALE, UNAVAILABLE -> "File inventory · Stale";
            };
        }
        var identity = new ProfileIdentity(candidate.key().sourceId(), candidate.key().nodeId());
        var memberships = membership == null ? List.<OrganizationSettings.EffectiveMembership>of()
                : membership.effectiveProfileTags(identity, ancestors);
        Set<String> tags = memberships.stream().map(OrganizationSettings.EffectiveMembership::tagId)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        var inheritedOrigins = memberships.stream().flatMap(item -> item.inheritedFrom().stream()).distinct()
                .map(group -> String.join(" / ", groups.subList(0, ancestors.indexOf(group) + 1))).toList();
        return new Result(candidate.key(), profile.name(), account + host + ":" + profile.port(),
                source, String.join(" / ", groups), ambiguous, tags, List.copyOf(ancestors), facets, inheritedOrigins);
    }

    private static long score(IndexedResult profile, String query, String[] terms) {
        if (profile.fields().getFirst().equals(query)) {
            return 0;
        }
        long total = 1;
        for (var term : terms) {
            int best = Integer.MAX_VALUE;
            for (var field : profile.fields()) {
                best = Math.min(best, match(field, term));
            }
            if (best == Integer.MAX_VALUE) {
                return -1;
            }
            total += best;
        }
        return total;
    }

    private static int match(String field, String term) {
        if (field.startsWith(term)) {
            return 0;
        }
        if (field.contains(term)) {
            return 1;
        }
        int next = 0;
        for (int index = 0; index < term.length(); index++) {
            int found = field.indexOf(term.charAt(index), next);
            if (found < 0) {
                return Integer.MAX_VALUE;
            }
            next = found + 1;
        }
        return 2;
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT);
    }
}
