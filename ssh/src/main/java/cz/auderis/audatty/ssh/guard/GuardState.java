package cz.auderis.audatty.ssh.guard;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

/** What the server said about one safety net, read through a login of its own. */
public sealed interface GuardState {
    record Armed(Duration remaining) implements GuardState {}
    record Kept() implements GuardState {}
    record Restoring() implements GuardState {}
    record Restored() implements GuardState {}
    record Failed() implements GuardState {}
    /** The server restarted, so the countdown is gone. */
    record Interrupted() implements GuardState {}
    record NotFound() implements GuardState {}
    /** The server did not start the safety net. */
    record Refused(Reason reason) implements GuardState {}
    /** The login worked or was sent, but the answer is unusable. */
    record Unknown() implements GuardState {}

    enum Reason { GUARD_ALREADY_ACTIVE, GUARD_UNSUPPORTED, GUARD_BASELINE_INVALID, GUARD_RULES_NOT_PERMANENT }

    /** The most output of one answer that is read. */
    int LIMIT = 1024;

    /**
     * Reads the answer to a state request. Anything that is not exactly the expected form is {@link Unknown}.
     *
     * @param id     the safety net that was asked about
     * @param output the ID, then {@code none}, or the status line, the current boot ID and the uptime in seconds
     */
    static GuardState parse(String id, byte[] output) {
        if (output.length > LIMIT) return new Unknown();
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(output)).toString();
        } catch (CharacterCodingException invalid) {
            return new Unknown();
        }
        if (!text.endsWith("\n") || text.chars().anyMatch(value -> value != '\n' && Character.isISOControl(value))) {
            return new Unknown();
        }
        var lines = List.of(text.substring(0, text.length() - 1).split("\n", -1));
        if (!lines.getFirst().equals(id)) return new Unknown();
        if (lines.size() == 2 && lines.get(1).equals("none")) return new NotFound();
        return lines.size() == 4 ? Status.state(lines.get(1), lines.get(2), lines.get(3)) : new Unknown();
    }

    /** The status line that the runner writes. */
    final class Status {
        private static final Pattern LINE = Pattern.compile("audatty-guard;1;(armed|restoring|kept|restored|failed|refused);"
                + "(-|GUARD_[A-Z_]{1,40});[a-z]{1,16};(\\d{1,12});([0-9a-f-]{36})");
        private static final Pattern BOOT = Pattern.compile("[0-9a-f-]{36}");
        private static final Pattern UPTIME = Pattern.compile("\\d{1,12}");

        private Status() {}

        private static GuardState state(String status, String boot, String uptime) {
            var line = LINE.matcher(status);
            if (!line.matches() || !BOOT.matcher(boot).matches() || !UPTIME.matcher(uptime).matches()) return new Unknown();
            boolean restarted = !line.group(4).equals(boot);
            return switch (line.group(1)) {
                case "armed" -> restarted ? new Interrupted()
                        : new Armed(Duration.ofSeconds(Math.max(0, Long.parseLong(line.group(3)) - Long.parseLong(uptime))));
                case "restoring" -> restarted ? new Interrupted() : new Restoring();
                case "kept" -> new Kept();
                case "restored" -> new Restored();
                case "failed" -> new Failed();
                default -> refused(line.group(2));
            };
        }

        private static GuardState refused(String reason) {
            for (var known : Reason.values()) {
                if (known.name().equals(reason)) return new Refused(known);
            }
            return new Unknown();
        }
    }
}
