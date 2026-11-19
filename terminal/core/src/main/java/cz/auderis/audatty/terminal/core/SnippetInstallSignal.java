package cz.auderis.audatty.terminal.core;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Set;
import java.util.regex.Pattern;

/** One advisory observation from a foreground installer. Plain text fields are private to its review. */
public record SnippetInstallSignal(String run, int revision, int sequence, int item, Detail detail) {
    public static final String OSC = "8248";
    private static final Pattern RUN = Pattern.compile("[a-f0-9]{32}");
    private static final Pattern NUMBER = Pattern.compile("0|[1-9][0-9]{0,8}");
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_-]{0,63}");
    private static final Set<String> ACTIONS = Set.of("create", "replace", "current", "mkdir", "blocked", "link");
    private static final Set<String> RESULTS = Set.of("installed", "current", "skipped");
    private static final Set<String> REASONS = Set.of("target_changed", "conflict", "prerequisite", "invalid_report",
            "io", "limit", "interrupted", "unsupported", "unsafe_path");

    public sealed interface Detail permits Ready, Effect, EffectResult, Result, Failure, Boundary {}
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
