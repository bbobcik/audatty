package cz.auderis.audatty.terminal.core;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Set;
import java.util.regex.Pattern;

/** One advisory observation from a foreground installer. Plain text fields are private to its review. */
public record SnippetInstallSignal(String run, int revision, int sequence, int item, Detail detail, int version, String phase) {
    public SnippetInstallSignal(String run, int revision, int sequence, int item, Detail detail) {
        this(run, revision, sequence, item, detail, 1, "legacy");
    }
    public static final String OSC = "8248";
    private static final Pattern RUN = Pattern.compile("[a-f0-9]{32}");
    private static final Pattern NUMBER = Pattern.compile("0|[1-9][0-9]{0,8}");
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_-]{0,63}");
    private static final Set<String> ACTIONS = Set.of("create", "replace", "current", "mkdir", "blocked", "link");
    private static final Set<String> RESULTS = Set.of("installed", "current", "skipped");
    private static final Set<String> REASONS = Set.of("target_changed", "conflict", "prerequisite", "invalid_report",
            "io", "limit", "interrupted", "unsupported", "unsafe_path");

    public sealed interface Detail permits Ready, Effect, EffectResult, Result, Failure, Boundary, ManifestChunk, InspectionEnd, Context {}
    public record ManifestChunk(int offset, String hex) implements Detail {
        @Override public String toString() { return "Manifest chunk"; }
    }
    public record InspectionEnd(int recordCount, int effectCount, int manifestBytes, long expiresAt, String digest) implements Detail {
        @Override public String toString() { return "Inspection complete"; }
    }
    public record Context(String account, String host, String home, String shell, String fingerprint, String cwd, String startupRoot) implements Detail {
        @Override public String toString() { return "Foreground context"; }
    }
    public record Ready(String account, String host, String home, String shell) implements Detail {
        @Override public String toString() { return "Installer ready"; }
    }
    public record Effect(String id, String action, String path, String summary) implements Detail {
        @Override public String toString() { return "Installer effect (" + action + ")"; }
    }
    public record Result(String outcome) implements Detail {}
    public record EffectResult(String id, String outcome) implements Detail {}
    public record Failure(String reason) implements Detail {}
    public enum Boundary implements Detail { INSPECTED, APPLYING, CANCELLED, END }

    public static SnippetInstallSignal parse(String value, int payloadBytes) {
        if (payloadBytes > 8192 || value.length() > 8192) return null;
        if (value.startsWith("audatty-install;2;")) return parseStaged(value);
        var f = value.split(";", 12);
        if (f.length < 7 || !"audatty-install".equals(f[0]) || !"1".equals(f[1]) || !RUN.matcher(f[2]).matches()
                || !NUMBER.matcher(f[3]).matches() || !NUMBER.matcher(f[4]).matches() || !NUMBER.matcher(f[5]).matches()) return null;
        int revision = Integer.parseInt(f[3]);
        int seq = Integer.parseInt(f[4]);
        int item = Integer.parseInt(f[5]);
        if (revision == 0 || seq == 0 || item > 256) return null;
        try {
            Detail detail = switch (f[6]) {
                case "ready" -> f.length == 11 && item == 0 ? new Ready(text(f[7]), text(f[8]), text(f[9]), text(f[10])) : null;
                case "effect" -> f.length == 11 && item > 0 && ID.matcher(f[7]).matches() && ACTIONS.contains(f[8])
                        ? new Effect(f[7], f[8], text(f[9]), text(f[10])) : null;
                case "result" -> f.length == 8 && item > 0 && (RESULTS.contains(f[7]) || "partial".equals(f[7])) ? new Result(f[7]) : null;
                case "effect-result" -> f.length == 9 && item > 0 && ID.matcher(f[7]).matches() && RESULTS.contains(f[8])
                        ? new EffectResult(f[7], f[8]) : null;
                case "failure" -> f.length == 8 && REASONS.contains(f[7]) ? new Failure(f[7]) : null;
                case "inspected" -> f.length == 7 && item == 0 ? Boundary.INSPECTED : null;
                case "applying" -> f.length == 7 && item == 0 ? Boundary.APPLYING : null;
                case "cancelled" -> f.length == 7 && item == 0 ? Boundary.CANCELLED : null;
                case "end" -> f.length == 7 && item == 0 ? Boundary.END : null;
                default -> null;
            };
            return detail == null ? null : new SnippetInstallSignal(f[2], revision, seq, item, detail);
        } catch (IllegalArgumentException | CharacterCodingException invalidText) {
            return null;
        }
    }

    private static SnippetInstallSignal parseStaged(String value) {
        var f = value.split(";", -1);
        if (f.length < 8 || !RUN.matcher(f[2]).matches() || !NUMBER.matcher(f[3]).matches()
                || !NUMBER.matcher(f[5]).matches() || !NUMBER.matcher(f[6]).matches()
                || !Set.of("discovery", "inspect", "apply").contains(f[4])) return null;
        int revision = Integer.parseInt(f[3]), sequence = Integer.parseInt(f[5]), item = Integer.parseInt(f[6]);
        if (revision < 1 || sequence < 1 || item > 256) return null;
        try {
            Detail detail = switch (f[7]) {
                case "context" -> f.length == 15 && item == 0 ? new Context(text(f[8]), text(f[9]), text(f[10]), text(f[11]),
                        text(f[12]), text(f[13]), text(f[14])) : null;
                case "effect" -> f.length == 12 && item > 0 && ID.matcher(f[8]).matches() && ACTIONS.contains(f[9])
                        ? new Effect(f[8], f[9], text(f[10]), text(f[11])) : null;
                case "manifest-chunk" -> f.length == 10 && item == 0 && NUMBER.matcher(f[8]).matches()
                        && f[9].matches("(?:[0-9a-f]{2}){1,2048}") ? new ManifestChunk(Integer.parseInt(f[8]), f[9]) : null;
                case "inspection-end" -> inspectionEnd(f, item);
                case "effect-result" -> f.length == 10 && item > 0 && ID.matcher(f[8]).matches() && RESULTS.contains(f[9])
                        ? new EffectResult(f[8], f[9]) : null;
                case "result" -> f.length == 9 && item > 0 && (RESULTS.contains(f[8]) || "partial".equals(f[8])) ? new Result(f[8]) : null;
                case "failure" -> f.length == 9 && REASONS.contains(f[8]) ? new Failure(f[8]) : null;
                case "end" -> f.length == 8 && item == 0 ? Boundary.END : null;
                default -> null;
            };
            return detail == null ? null : new SnippetInstallSignal(f[2], revision, sequence, item, detail, 2, f[4]);
        } catch (IllegalArgumentException | CharacterCodingException invalid) { return null; }
    }

    private static Detail inspectionEnd(String[] f, int item) {
        if (f.length != 13 || item != 0 || !f[12].matches("[0-9a-f]{64}")) return null;
        for (int i = 8; i <= 10; i++) if (!NUMBER.matcher(f[i]).matches()) return null;
        if (!f[11].matches("[0-9]{1,12}")) return null;
        int count = Integer.parseInt(f[8]), effects = Integer.parseInt(f[9]), bytes = Integer.parseInt(f[10]);
        return count <= 2048 && effects <= 256 && bytes <= 1_048_576
                ? new InspectionEnd(count, effects, bytes, Long.parseLong(f[11]), f[12]) : null;
    }

    private static String text(String field) throws CharacterCodingException {
        if (field.isEmpty()) throw new IllegalArgumentException();
        var bytes = HexFormat.of().parseHex(field);
        var decoded = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        if (decoded.codePoints().anyMatch(cp -> Character.isISOControl(cp) || Character.getType(cp) == Character.FORMAT
                || cp == 0x2028 || cp == 0x2029)) throw new IllegalArgumentException();
        return decoded;
    }

    @Override public String toString() { return "Installer report " + sequence + " for item " + item; }
}
