package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;

public record DisplayAppearanceProfile(DisplayId display, String label, DisplayAppearanceSnapshot appearance) {
    public DisplayAppearanceProfile {
        Objects.requireNonNull(display);
        Objects.requireNonNull(appearance);
        label = Objects.requireNonNullElse(label, "").strip();
    }

    public record DisplayId(String value) {
        public DisplayId {
            if (value == null || value.isBlank()) throw new IllegalArgumentException("Display identity is required.");
        }
    }

    public enum Kind { APPLICATION, GROUP, CONNECTION, IMPORTED }

    public record Scope(Kind kind, String sourceId, String targetId) {
        public Scope {
            Objects.requireNonNull(kind);
            sourceId = Objects.requireNonNullElse(sourceId, "");
            targetId = Objects.requireNonNullElse(targetId, "");
            boolean valid = kind == Kind.APPLICATION ? sourceId.isEmpty() && targetId.isEmpty()
                    : !sourceId.isBlank() && !targetId.isBlank();
            if (!valid) throw new IllegalArgumentException("Invalid display appearance scope.");
        }

        public static Scope application() { return new Scope(Kind.APPLICATION, "", ""); }
        public static Scope group(GroupIdentity group) { return new Scope(Kind.GROUP, group.sourceId(), group.groupId()); }
        public static Scope connection(ProfileIdentity profile) {
            return new Scope(Kind.CONNECTION, profile.sourceId(), profile.profileId());
        }
        public static Scope imported(String sourceId, String overlayKey) { return new Scope(Kind.IMPORTED, sourceId, overlayKey); }
    }

    public record Scoped(Scope scope, List<DisplayAppearanceProfile> profiles) {
        public Scoped {
            Objects.requireNonNull(scope);
            if (scope.kind() == Kind.IMPORTED) throw new IllegalArgumentException("Imported display profiles belong in their overlay.");
            profiles = validateProfiles(profiles, scope.kind() == Kind.APPLICATION);
        }
    }

    static List<DisplayAppearanceProfile> validateProfiles(List<DisplayAppearanceProfile> profiles, boolean applicationScope) {
        var result = profiles == null ? List.<DisplayAppearanceProfile>of() : List.copyOf(profiles);
        var ids = new HashSet<DisplayId>();
        for (var profile : result) {
            if (!ids.add(profile.display())) throw new IllegalArgumentException("A display appears twice in the same scope.");
            if (applicationScope != (profile.appearance().padding() != null)) {
                throw new IllegalArgumentException("Display profiles capture terminal padding at application scope.");
            }
        }
        return result;
    }
}
