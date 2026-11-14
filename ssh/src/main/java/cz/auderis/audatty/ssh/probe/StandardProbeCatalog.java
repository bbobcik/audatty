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

    private static final List<Entry> ENTRIES = List.of(
            entry("whoami", "Current user", "whoami", "account", "[\\p{L}\\p{N}_.\\\\@-]{1,128}"),
            entry("pwd", "Default working directory", "pwd", "path", "/[^\\p{Cntrl}]{0,1023}"),
            entry("uname", "Operating system", "uname -s", "system", "[A-Za-z0-9_.-]{1,128}"),
            entry("kernel-version", "Kernel version", "uname -r", "version", "[A-Za-z0-9_.+-]{1,128}"),
            entry("ssh-service", "SSH service state", "systemctl is-active ssh.service", "state",
                    "active|inactive|failed|activating|deactivating|reloading|unknown"),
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

    static boolean parses(SshProbeDefinition definition) {
        return ENTRIES.stream().anyMatch(entry -> entry.definition().equals(definition));
    }

    static Optional<Map<String, String>> parse(SshProbeDefinition definition, String output) {
        return ENTRIES.stream().filter(entry -> entry.definition().equals(definition)).findFirst()
                .filter(entry -> entry.pattern().matcher(output.strip()).matches())
                .map(entry -> Map.of(entry.field(), output.strip()));
    }
}
