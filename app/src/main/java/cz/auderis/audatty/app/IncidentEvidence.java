package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.CommandRanges;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.app.semantic.SessionSemanticSnapshot;
import cz.auderis.audatty.ssh.SshConnectionBinding;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import cz.auderis.audatty.terminal.core.TerminalScreen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/** Composes a bounded local artifact from the operator's selected items. */
final class IncidentEvidence {
    static final int MAX_ITEMS = 8;
    static final int MAX_ITEM_CHARACTERS = 8_192;
    static final int MAX_NOTES_CHARACTERS = 2_048;
    static final String REDACTED = "[redacted]";

    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cc}\\p{Cf}&&[^\\t\\n]]");
    private static final Pattern PRIVATE_KEY = Pattern.compile(
            "(?is)-----BEGIN [^-\\n]*PRIVATE KEY-----.*?(?:-----END [^-\\n]*PRIVATE KEY-----|\\z)");
    private static final Pattern URI_CREDENTIALS = Pattern.compile("(?i)(\\b[a-z][a-z0-9+.-]*://)[^/\\s@]+@");
    private static final Pattern CREDENTIAL_LINE = Pattern.compile(
            "(?i)(\\bauthorization\\s*[:=]\\s*|\\b(?:[\\w-]*)(?:password|passwd|passphrase|secret|token|api[-_ ]?key|cookie)"
                    + "\\s*[:=]\\s*|--(?:[\\w-]*)(?:password|passwd|passphrase|secret|token|api[-_]?key|cookie)(?:\\s+|=))[^\\n]+");

    private IncidentEvidence() {}

    record Item(String source, Instant observedAt, String content) {}

    record Target(String profileKey, SessionIdentity identity) {}

    record ProbeSummary(String profileKey, String host, int port, String account, Instant observedAt, SshProbeResult result) {
        Item item() {
            return new Item("Probe summary", observedAt, "%s  %s  %s  Exit %s  stdout %d bytes  stderr %d bytes".formatted(
                    result.probeId(), result.status(), result.duration(),
                    result.exitCode().isPresent() ? result.exitCode().getAsInt() : "unknown",
                    result.stdoutBytes(), result.stderrBytes()));
        }
    }

    static List<ProbeSummary> matchingProbes(Target target, List<ProbeSummary> summaries) {
        if (target.profileKey().isBlank()) {
            return List.of();
        }
        return summaries.stream().filter(summary -> target.profileKey().equals(summary.profileKey())
                && target.identity().remoteHost().equalsIgnoreCase(summary.host())
                && target.identity().remotePort() == summary.port()
                && target.identity().username().equals(summary.account())).toList();
    }

    static Item connection(SessionSemanticSnapshot snapshot, SessionIdentity identity) {
        return new Item("Connection context", snapshot.updatedAt(), "%s@%s, port %d%nState: %s%nSession started: %s"
                .formatted(identity.username(), identity.remoteHost(), identity.remotePort(),
                        snapshot.connectionState().orElse("Unknown"),
                        snapshot.sessionStartedAt().map(Instant::toString).orElse("Unknown")));
    }

    static Item diagnostics(SessionSemanticSnapshot snapshot) {
        var health = snapshot.connectionHealth();
        var summary = new StringBuilder("Received %d bytes  •  Sent %d bytes  •  Reconnects %d"
                .formatted(health.bytesReceived(), health.bytesSent(), health.reconnectCount()));
        snapshot.recentConnectionSteps().stream().skip(Math.max(0, snapshot.recentConnectionSteps().size() - 12L))
                .forEach(step -> summary.append('\n').append(step.observedAt()).append("  ")
                        .append(step.step()).append("  ").append(step.status()));
        return new Item("Session diagnostics", snapshot.updatedAt(), summary.toString());
    }

    static Item verifiedSshPath(SshConnectionBinding binding, Instant observedAt) {
        var summary = new StringBuilder("Verified SSH path for attempt ").append(binding.attemptId());
        var path = binding.verifiedPath();
        for (int index = 0; index < path.size(); index++) {
            var hop = path.get(index);
            summary.append("\nHop ").append(index + 1).append(index == path.size() - 1 ? " (destination)" : " (bastion)")
                    .append("  ").append(hop.account()).append('@').append(hop.host()).append(", port ").append(hop.port())
                    .append("  ").append(hop.hostKeyFingerprint());
        }
        return new Item("Verified SSH path", observedAt, summary.toString());
    }

    static Optional<Item> command(TerminalScreen screen, CommandRanges.Block block, int number) {
        return CommandRanges.sample(screen, block.output(), block.end()).map(output -> {
            String command = CommandRanges.sample(screen, block.command(), block.output())
                    .map(capture -> capture.plainText(true, false)).orElse("(command text unavailable)");
            return new Item("Command %d • OSC 133 • Exit %s".formatted(number,
                    block.exitCode() == null ? "unknown" : block.exitCode()), block.completedAt(),
                    "Command\n" + command + "\nOutput\n" + output.plainText(true, false));
        });
    }

    static String preview(List<Item> selected, String notes, Instant now) {
        if (selected.size() > MAX_ITEMS || notes.length() > MAX_NOTES_CHARACTERS
                || selected.stream().anyMatch(item -> item.content().length() > MAX_ITEM_CHARACTERS)) {
            throw new IllegalArgumentException("Choose up to " + MAX_ITEMS + " items and shorten any long excerpts or notes.");
        }
        if (selected.isEmpty() && notes.isBlank()) {
            throw new IllegalArgumentException("Select evidence or enter a note.");
        }
        var text = new StringBuilder("Audatty incident evidence\nPrepared ").append(now).append('\n');
        for (Item item : selected) {
            text.append('\n').append(redact(item.source())).append("  •  ").append(item.observedAt()).append('\n')
                    .append(redact(item.content())).append('\n');
        }
        if (!notes.isBlank()) {
            text.append("\nOperator notes\n").append(redact(notes)).append('\n');
        }
        return text.toString();
    }

    private static String redact(String text) {
        String visible = INVISIBLE.matcher(text.replace("\r\n", "\n").replace('\r', '\n')).replaceAll("");
        String withoutKeys = PRIVATE_KEY.matcher(visible).replaceAll(REDACTED);
        String withoutUriCredentials = URI_CREDENTIALS.matcher(withoutKeys).replaceAll("$1" + REDACTED + "@");
        return CREDENTIAL_LINE.matcher(withoutUriCredentials).replaceAll("$1" + REDACTED);
    }

    static void write(Path path, String reviewedText) throws IOException {
        Files.writeString(path, reviewedText, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
    }
}
