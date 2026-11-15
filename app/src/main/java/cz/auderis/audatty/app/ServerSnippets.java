package cz.auderis.audatty.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Bundled templates for an explicitly selected interactive server shell. */
final class ServerSnippets {
    enum Shell {
        BASH("Bash"), ZSH("Zsh"), FISH("fish");
        private final String label;
        Shell(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    enum Task {
        PUBLIC_KEY("Install SSH Public Key"), ANSI_PROMPT("Set Up ANSI Prompt"), SUDO_ASKPASS("Enable sudo Askpass");
        private final String label;
        Task(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    private ServerSnippets() {}

    static String render(Task task, Shell shell, String publicKey) throws IOException {
        return switch (task) {
            case PUBLIC_KEY -> {
                if (publicKey == null || publicKey.isBlank()) throw new IOException("Select an OpenSSH .pub file.");
                String body = expand(load("public-key.sh"), Map.of("PUBLIC_KEY", quotePosix(publicKey)));
                yield shell == Shell.FISH ? "command sh -c " + quoteFish(body) + "\n" : body;
            }
            case ANSI_PROMPT -> load(switch (shell) {
                case BASH -> "prompt.bash";
                case ZSH -> "prompt.zsh";
                case FISH -> "prompt.fish";
            });
            case SUDO_ASKPASS -> {
                String body = load("sudo-body.sh");
                yield shell == Shell.FISH
                        ? expand(load("sudo.fish"), Map.of("SUDO_BODY", quoteFish(body)))
                        : expand(load("sudo.sh"), Map.of("SUDO_BODY", body.stripTrailing()));
            }
        };
    }

    private static String expand(String template, Map<String, String> values) {
        var marker = java.util.regex.Pattern.compile("@@([A-Z_]+)@@").matcher(template);
        return marker.replaceAll(match -> java.util.regex.Matcher.quoteReplacement(
                java.util.Objects.requireNonNull(values.get(match.group(1)), "Missing snippet template variable")));
    }

    private static String load(String name) throws IOException {
        try (var stream = ServerSnippets.class.getResourceAsStream("snippets/" + name)) {
            if (stream == null) throw new IOException("A bundled snippet is missing. Reinstall Audatty and try again.");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }

    private static String quotePosix(String value) { return "'" + value.replace("'", "'\"'\"'") + "'"; }
    private static String quoteFish(String value) { return "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'"; }
}
