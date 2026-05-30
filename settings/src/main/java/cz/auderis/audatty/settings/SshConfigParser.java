package cz.auderis.audatty.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<SshConfigHost> hosts = new ArrayList<>();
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
                    current.addTo(hosts);
                }
                current = new HostBuilder(value);
            } else if (current != null) {
                current.apply(key, value);
            }
        }
        if (current != null) {
            current.addTo(hosts);
        }
        return List.copyOf(hosts);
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
        private String hostName = "";
        private String user = "";
        private int port = 22;
        private String identityFile = "";

        private HostBuilder(String value) {
            this.patterns = List.of(value.trim()
                                         .split("\\s+"));
        }

        private void apply(String key, String value) {
            switch (key.toLowerCase(Locale.ROOT)) {
                case "hostname" -> hostName = unquote(value);
                case "user" -> user = unquote(value);
                case "port" -> port = parsePort(value);
                case "identityfile" -> identityFile = unquote(value);
                default -> unsupported.add(key);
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
                return Integer.parseInt(trimmedValue);
            } catch (NumberFormatException exception) {
                unsupported.add("Port");
                return 22;
            }
        }

        private void addTo(List<SshConfigHost> hosts) {
            for (String pattern : patterns) {
                if (pattern.isBlank() || pattern.equals("*") || pattern.startsWith("!")) {
                    continue;
                }
                hosts.add(new SshConfigHost(pattern, hostName.isBlank() ? pattern : hostName, user, port, identityFile, unsupported));
            }
        }
    }
}
