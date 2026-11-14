package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;

import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreeNode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Searchable projection of the saved profiles currently published in the connection tree. */
final class ConnectionInventory {
    private static final Comparator<Result> DISPLAY_ORDER = Comparator
            .comparing(Result::name, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(result -> result.key().sourceId())
            .thenComparing(Result::groups, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Result::destination, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(result -> result.key().nodeId());

    record Result(ConnectionNodeKey key, String name, String destination, String provenance, String groups,
                  boolean ambiguous) { }

    private record Candidate(DefaultMutableTreeNode node, ConnectionNodeKey key) { }

    private record IndexedResult(Result result, List<String> fields) {
        IndexedResult(Result result) {
            this(result, List.of(result.name(), result.destination(), result.provenance(), result.groups(),
                    result.key().sourceId(), result.key().nodeId()).stream().map(ConnectionInventory::normalize).toList());
        }
    }

    private record RankedResult(Result result, long score) { }

    private final List<IndexedResult> profiles;

    private ConnectionInventory(List<IndexedResult> profiles) {
        this.profiles = profiles;
    }

    static ConnectionInventory capture(DefaultMutableTreeNode root) {
        var candidates = candidates(root);
        var counts = new HashMap<ConnectionNodeKey, Integer>();
        candidates.forEach(candidate -> counts.merge(candidate.key(), 1, Integer::sum));
        return new ConnectionInventory(candidates.stream()
                .map(candidate -> describe(candidate, counts.get(candidate.key()) > 1))
                .sorted(DISPLAY_ORDER).map(IndexedResult::new).toList());
    }

    List<Result> search(String query) {
        var normalized = normalize(query.strip());
        if (normalized.isEmpty()) {
            return profiles.stream().map(IndexedResult::result).toList();
        }
        var terms = normalized.split("\\s+");
        return profiles.stream().map(profile -> new RankedResult(profile.result(), score(profile, normalized, terms)))
                .filter(match -> match.score() >= 0)
                .sorted(Comparator.comparingLong(RankedResult::score))
                .map(RankedResult::result).toList();
    }

    static Optional<DefaultMutableTreeNode> resolve(DefaultMutableTreeNode root, Result selected) {
        if (selected.ambiguous()) {
            return Optional.empty();
        }
        var matches = candidates(root).stream().filter(candidate -> candidate.key().equals(selected.key())).limit(2).toList();
        if (matches.size() != 1 || !describe(matches.getFirst(), false).equals(selected)) {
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

    private static Result describe(Candidate candidate, boolean ambiguous) {
        var server = (ServerNode) candidate.node().getUserObject();
        var profile = server.profile();
        var host = profile.host().contains(":") && !profile.host().startsWith("[")
                ? "[" + profile.host() + "]" : profile.host();
        var account = profile.username().isBlank() ? "" : profile.username() + "@";
        var groups = new ArrayList<String>();
        for (TreeNode item : candidate.node().getPath()) {
            if (item instanceof DefaultMutableTreeNode node && node.getUserObject() instanceof GroupNode group && group.persisted) {
                groups.add(group.name());
            }
        }
        String source = switch (candidate.key().sourceId()) {
            case "internal" -> "Audatty";
            case "ssh-config" -> "OpenSSH startup snapshot";
            default -> candidate.key().sourceId();
        };
        return new Result(candidate.key(), profile.name(), account + host + ":" + profile.port(),
                source, String.join(" / ", groups), ambiguous);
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
