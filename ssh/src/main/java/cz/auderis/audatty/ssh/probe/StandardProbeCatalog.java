package cz.auderis.audatty.ssh.probe;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** Fixed, explicitly selected probes with small typed projections. */
public final class StandardProbeCatalog {
    private StandardProbeCatalog() {}

    private record Entry(SshProbeDefinition definition, String field, Pattern pattern) {}

    // The values that os-release(5) allows for ID and VERSION_ID.
    private static final Pattern RELEASE_ID = Pattern.compile("[a-z0-9._-]{1,64}");
    private static final Pattern RELEASE_VERSION = Pattern.compile("[A-Za-z0-9._-]{0,64}");

    private static final List<Entry> ENTRIES = List.of(
            entry("whoami", "Current user", "whoami", "account", "[\\p{L}\\p{N}_.\\\\@-]{1,128}"),
            entry("pwd", "Default working directory", "pwd", "path", "/[^\\p{Cntrl}]{0,1023}"),
            entry("uname", "Operating system", "uname -s", "system", "[A-Za-z0-9_.-]{1,128}"),
            entry("kernel-version", "Kernel version", "uname -r", "version", "[A-Za-z0-9_.+-]{1,128}"),
            entry("ssh-service", "SSH service state", "systemctl is-active ssh.service sshd.service", "state",
                    "active|inactive|failed|activating|deactivating|reloading|unknown"),
            entry("platform-release", "Distribution release", "cat /etc/os-release", "release",
                    RELEASE_ID.pattern() + "( " + RELEASE_VERSION.pattern() + ")?"),
            entry("load-average", "Linux load average", "cat /proc/loadavg", "load",
                    "\\d{1,9}\\.\\d{1,4} \\d{1,9}\\.\\d{1,4} \\d{1,9}\\.\\d{1,4} \\d{1,9}/\\d{1,9} \\d{1,12}"));

    private static Entry entry(String id, String name, String command, String field, String validation) {
        return new Entry(new SshProbeDefinition(id, name, name, command, Duration.ofSeconds(5),
                SshProbeRiskLevel.READ_ONLY, "audatty:" + id, List.of(command.split(" ", 2)[0])),
                field, Pattern.compile(validation));
    }

    public static List<SshProbeDefinition> definitions() {
        return ENTRIES.stream().map(Entry::definition).toList();
    }

    /** Requires the full fixed projection and a clean, affirmative result before releasing a batch. */
    public static boolean hasPositiveEvidence(SshProbeDefinition definition, SshProbeResult result, String account) {
        if (!definition.id().equals(result.probeId()) || result.status() != SshProbeStatus.SUCCEEDED
                || result.exitCode().orElse(-1) != 0 || result.stdoutBytes() == 0 || result.stderrBytes() != 0) {
            return false;
        }
        return ENTRIES.stream().filter(entry -> entry.definition().equals(definition)).anyMatch(entry -> {
            var facts = result.parsedFields();
            String value = facts.get(entry.field());
            return facts.size() == 1 && value != null && entry.pattern().matcher(value).matches()
                    && switch (definition.id()) {
                        case "whoami" -> value.equals(account);
                        case "ssh-service" -> "active".equals(value);
                        default -> true;
                    };
        });
    }

    /** Validates an observation independently of a positive canary decision. */
    public static boolean observed(String probe, String status, Integer exitCode, int stdoutBytes, int stderrBytes,
                                   Map<String, String> fields) {
        if (exitCode == null || stdoutBytes <= 0 || stdoutBytes > 2048 || stderrBytes != 0) return false;
        return ENTRIES.stream().filter(entry -> entry.definition().id().equals(probe)).anyMatch(entry -> {
            String value = fields.get(entry.field());
            if (fields.size() != 1 || value == null || !entry.pattern().matcher(value).matches()) return false;
            if ("ssh-service".equals(probe)) {
                return ("active".equals(value) && exitCode == 0 && "SUCCEEDED".equals(status))
                        || ("inactive".equals(value) && exitCode == 3 && "FAILED".equals(status));
            }
            return exitCode == 0 && "SUCCEEDED".equals(status);
        });
    }

    static boolean parses(SshProbeDefinition definition) {
        return ENTRIES.stream().anyMatch(entry -> entry.definition().equals(definition));
    }

    static Optional<Map<String, String>> parse(SshProbeDefinition definition, String output) {
        return ENTRIES.stream().filter(entry -> entry.definition().equals(definition)).findFirst().flatMap(entry -> {
            String value = switch (definition.id()) {
                case "ssh-service" -> serviceState(entry.pattern(), output.strip());
                case "platform-release" -> release(output);
                default -> output.strip();
            };
            return entry.pattern().matcher(value).matches() ? Optional.of(Map.of(entry.field(), value)) : Optional.empty();
        });
    }

    /**
     * Reduces /etc/os-release to its ID and VERSION_ID, such as "rocky 9.4", and drops everything else.
     * A later assignment replaces an earlier one. Returns an empty string without an ID or with another value form.
     */
    private static String release(String output) {
        String id = "";
        String version = "";
        for (String line : output.lines().toList()) {
            if (line.startsWith("ID=")) id = unquoted(line.substring(3));
            else if (line.startsWith("VERSION_ID=")) version = unquoted(line.substring(11));
        }
        if (!RELEASE_ID.matcher(id).matches() || !RELEASE_VERSION.matcher(version).matches()) return "";
        return version.isEmpty() ? id : id + " " + version;
    }

    private static String unquoted(String assigned) {
        String value = assigned.stripTrailing();
        int last = value.length() - 1;
        boolean quoted = last > 0 && value.charAt(0) == value.charAt(last) && "\"'".indexOf(value.charAt(0)) >= 0;
        return quoted ? value.substring(1, last) : value;
    }

    /**
     * Reduces the answers for the two unit names of the SSH service to one state. Distributions use one name or both,
     * and a name that a server does not have reads as inactive or unknown. Returns an empty string for other output.
     */
    private static String serviceState(Pattern state, String output) {
        var states = output.lines().toList();
        if (states.size() != 2 || !states.stream().allMatch(line -> state.matcher(line).matches())) return "";
        if (states.contains("active")) return "active";
        return states.stream().filter(line -> !line.equals("inactive") && !line.equals("unknown")).findFirst()
                .orElse(states.contains("inactive") ? "inactive" : "unknown");
    }
}
