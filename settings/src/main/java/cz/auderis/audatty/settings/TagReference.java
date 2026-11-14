package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/** A stable reference in a saved view or named predicate. */
public record TagReference(Kind kind, String id) {
    public enum Kind { TAG, PREDICATE }

    public TagReference {
        java.util.Objects.requireNonNull(kind);
        requireId(id);
    }

    static void requireProfileKey(ProfileIdentity identity) {
        requireId(identity.sourceId());
        requireId(identity.profileId());
    }

    static void requireId(String id) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Enter a stable organization ID");
        }
    }

    static String requireLabel(String label) {
        if (label == null || label.isBlank()) {
            throw new IllegalArgumentException("Enter a nonblank label");
        }
        return label.strip();
    }

    static Set<String> ids(Set<String> values) {
        if (values == null || values.isEmpty()) {
            return Set.of();
        }
        values.forEach(TagReference::requireId);
        return Collections.unmodifiableSet(new TreeSet<>(values));
    }
}
