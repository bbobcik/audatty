package cz.auderis.audatty.app.snippets;

import java.time.Instant;
import java.util.*;

/** Immutable review identity and the state approved for one application. */
public record SnippetInstallPlan(Key key, Context context, Instant deadline, Manifest manifest, String digest) {
    public record Key(UUID run, int revision) {
        public Key { Objects.requireNonNull(run); if (revision < 1) throw new IllegalArgumentException("Invalid revision"); }
        public String token() { return run.toString().replace("-", ""); }
        @Override public String toString() { return "Install revision " + revision; }
    }
    public enum Phase { DISCOVERY, INSPECT, APPLY }
    public record Context(String account, String host, String home, String shell, String fingerprint, String cwd, String startupRoot) {
        @Override public String toString() { return "Foreground context"; }
    }
    public enum RecordKind { CONTEXT, INPUT, BASELINE, EFFECT, STATE, VALIDATION, MIGRATION, DEADLINE }
    public record Manifest(List<ManifestRecord> records) {
        public Manifest { records = List.copyOf(records); }
        @Override public String toString() { return "Install manifest (" + records.size() + " records)"; }
    }
    public record ManifestRecord(RecordKind kind, String id, SortedMap<String, String> fields) {
        public ManifestRecord {
            Objects.requireNonNull(kind);
            if (!id.matches("[a-zA-Z0-9_-]{1,64}") || fields.isEmpty()) throw new IllegalArgumentException("Invalid manifest record");
            fields = Collections.unmodifiableSortedMap(new TreeMap<>(fields));
            for (var field : fields.entrySet()) {
                if (!field.getKey().matches("[a-z][a-z0-9_-]{0,63}") || field.getValue().indexOf(0) >= 0)
                    throw new IllegalArgumentException("Invalid manifest field");
            }
        }
        @Override public String toString() { return "Manifest " + kind; }
    }
    @Override public String toString() { return "Reviewed install (" + key.revision() + ")"; }
}
