package cz.auderis.audatty.settings;

import cz.auderis.audatty.settings.EffectiveConnectionExplanation.Reason;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.UnsupportedDirective;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Parses the subset of OpenSSH client configuration needed to expose virtual servers.
 */
public final class SshConfigParser {

    private SshConfigParser() {
    }

    /**
     * Parses host blocks without performing filesystem or network access.
     */
    public static List<SshConfigHost> parse(String text) {
        return inspect(text).hosts();
    }

    /** Inspects the same subset used by launch and retains directive names for the explanation view. */
    public static Inspection inspect(String text) {
        if (text == null || text.isBlank()) {
            return new Inspection(List.of(), List.of());
        }
        List<SshConfigHost> hosts = new ArrayList<>();
        List<UnsupportedDirective> outOfScope = new ArrayList<>();
        HostBuilder current = null;
        for (String rawLine : text.split("\\R")) {
            String line = stripComment(rawLine).trim();
            if (line.isEmpty()) {
                continue;
            }
            int separator = firstWhitespace(line);
            String key = separator < 0 ? line : line.substring(0, separator);
            String value = separator < 0 ? "" : line.substring(separator)
                                                    .trim();
            if ("host".equalsIgnoreCase(key)) {
                if (current != null) {
                    current.addTo(hosts, outOfScope);
                }
                current = new HostBuilder(value);
            } else if (current != null) {
                current.apply(key, value);
            } else {
                directiveName(key).ifPresent(name -> outOfScope.add(new UnsupportedDirective(name, Reason.OUT_OF_SCOPE)));
            }
        }
        if (current != null) {
            current.addTo(hosts, outOfScope);
        }
        return new Inspection(hosts, outOfScope.stream().distinct().toList());
    }

    public record Inspection(List<SshConfigHost> hosts, List<UnsupportedDirective> outOfScope) {
        public Inspection {
            hosts = List.copyOf(hosts);
            outOfScope = List.copyOf(outOfScope);
        }
    }

    static Optional<String> directiveName(String token) {
        int equals = token.indexOf('=');
        String name = equals < 0 ? token : token.substring(0, equals);
        return name.matches("[a-zA-Z][a-zA-Z0-9-]{0,63}") ? Optional.of(name) : Optional.empty();
    }

    private static String stripComment(String line) {
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char ch = line.charAt(i);
            if (ch == '"') {
                quoted = !quoted;
            } else if (ch == '#' && !quoted) {
                return line.substring(0, i);
            }
        }
        return line;
    }

    private static int firstWhitespace(String line) {
        for (int i = 0; i < line.length(); i++) {
            if (Character.isWhitespace(line.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static final class HostBuilder {
        private final List<String> patterns;
        private final List<String> unsupported = new ArrayList<>();
        private final Set<String> explicitFields = new LinkedHashSet<>();
        private final Set<String> directiveNames = new LinkedHashSet<>();
        private String hostName = "";
        private String user = "";
        private int port = 22;
        private String identityFile = "";

        private HostBuilder(String value) {
            this.patterns = List.of(value.trim()
                                         .split("\\s+"));
        }

        private void apply(String key, String value) {
            directiveName(key).ifPresent(directiveNames::add);
            switch (key.toLowerCase(Locale.ROOT)) {
                case "hostname" -> {
                    hostName = unquote(value);
                    markExplicit("HostName", !hostName.isBlank());
                }
                case "user" -> {
                    user = unquote(value);
                    markExplicit("User", !user.isBlank());
                }
                case "port" -> port = parsePort(value);
                case "identityfile" -> {
                    identityFile = unquote(value);
                    markExplicit("IdentityFile", !identityFile.isBlank());
                }
                default -> unsupported.add(key);
            }
        }

        private void markExplicit(String name, boolean present) {
            if (present) {
                explicitFields.add(name);
            } else {
                explicitFields.remove(name);
            }
        }

        private String unquote(String value) {
            String trimmed = value.trim();
            if (trimmed.length() >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) {
                return trimmed.substring(1, trimmed.length() - 1);
            }
            return trimmed;
        }

        private int parsePort(String value) {
            try {
                final String trimmedValue = value.trim();
                int parsed = Integer.parseInt(trimmedValue);
                boolean valid = parsed > 0 && parsed <= 65_535;
                markExplicit("Port", valid);
                if (!valid) {
                    unsupported.add("Port");
                }
                return parsed;
            } catch (NumberFormatException exception) {
                markExplicit("Port", false);
                unsupported.add("Port");
                return 22;
            }
        }

        private void addTo(List<SshConfigHost> hosts, List<UnsupportedDirective> outOfScope) {
            int previousHostCount = hosts.size();
            boolean hasPrimaryAlias = false;
            for (String pattern : patterns) {
                if (pattern.isBlank() || pattern.equals("*") || pattern.startsWith("!")) {
                    continue;
                }
                boolean literal = SshConfigHost.isLiteralAlias(pattern);
                hosts.add(new SshConfigHost(pattern, hostName.isBlank() ? pattern : hostName, user, port, identityFile,
                        unsupported, explicitFields, literal && hasPrimaryAlias));
                hasPrimaryAlias |= literal;
            }
            if (previousHostCount == hosts.size()) {
                directiveNames.forEach(name -> outOfScope.add(new UnsupportedDirective(name, Reason.OUT_OF_SCOPE)));
            }
        }
    }
}
