package cz.auderis.audatty.settings;

import java.util.List;

/** Immutable, display-safe explanation of settings resolved for one source-qualified profile. */
public record EffectiveConnectionExplanation(
        ProfileIdentity profile,
        String profileName,
        SourceState sourceState,
        List<Entry> entries,
        List<UnsupportedDirective> unsupportedDirectives
) {
    public EffectiveConnectionExplanation {
        entries = List.copyOf(entries);
        unsupportedDirectives = List.copyOf(unsupportedDirectives);
    }

    public record ProfileIdentity(String sourceId, String profileId) { }

    public enum SourceState { LOCAL, IMPORTED_SNAPSHOT, SOURCE_CURRENT, SOURCE_STALE, AMBIGUOUS, UNAVAILABLE }

    public enum Layer { DEFAULT, APPLICATION, GROUP, PROFILE, IMPORT, OVERLAY }

    public enum Ownership { AUDATTY, EXTERNAL_READ_ONLY }

    public enum Reason { UNSUPPORTED, INVALID, OUT_OF_SCOPE, CONDITIONAL_SCOPE_UNSUPPORTED }

    public record Origin(Layer layer, String sourceId, String targetId, String label, Ownership ownership) { }

    public record Entry(String id, String label, String value, Origin origin) {
        public boolean usesDefaultKeepalive() {
            return id.equals("ssh.keepalive") && value.equals(EffectiveConnectionExplainer.DEFAULT_KEEPALIVE);
        }
    }

    /** Directive name only. Arguments can contain credentials or executable text. */
    public record UnsupportedDirective(String name, Reason reason) { }
}
