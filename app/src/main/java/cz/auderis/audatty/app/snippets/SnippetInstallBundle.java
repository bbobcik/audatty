package cz.auderis.audatty.app.snippets;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/** Both operator-started launch methods use exactly the same UTF-8 script. */
public final class SnippetInstallBundle {
    private final String run;
    private final String script;

    private SnippetInstallBundle(String run, String script) { this.run = run; this.script = script; }
    public String run() { return run; }
    public String script() { return script; }

    public static String discoveryCommand(String token) throws SnippetFailure {
        if (!token.matches("[0-9a-f]{32}")) throw new IllegalArgumentException("Invalid discovery token");
        try (var stream = SnippetInstallBundle.class.getResourceAsStream("install/discover.sh")) {
            if (stream == null) throw new IOException();
            // Use a printable one-line program even in shells without bracketed paste.
            String code = SnippetSourceFiles.read(stream).strip().replace("}\n", "}; ").replace("\n", "; ");
            return SnippetShell.GENERIC.prepareCommand(code) + " audatty " + token;
        } catch (IOException missing) {
            throw new SnippetFailure("SNIPPET_INSTALL_RESOURCE", null, 0, "Restore the bundled application files and try again.");
        }
    }

    public static SnippetInstallBundle prepare(UUID runId, List<RenderedInstallItem> items) throws SnippetFailure {
        var keys = new HashSet<SnippetLibrary.Key>();
        if (items.isEmpty() || items.size() > 256 || items.stream().anyMatch(item -> !keys.add(item.key()))) {
            throw new SnippetFailure("SNIPPET_INSTALL_SELECTION", null, 0, "Choose between 1 and 256 distinct snippets.");
        }
        var token = runId.toString().replace("-", "");
        var script = new StringBuilder("#!/bin/sh\nrun=").append(token).append("\npack_items() {\n");
        for (var item : items) {
            if (item.body().indexOf(0) >= 0) {
                throw new SnippetFailure("SNIPPET_INSTALL_BINARY", null, 0, "Remove NUL characters from the text snippet.");
            }
            script.append("    add_item ").append(item.key().shell().directory()).append(' ').append(item.key().id())
                    .append(item.spec().kind() == SnippetInstallSpec.Kind.FILE ? " file " : " installer ")
                    .append(SnippetShell.BASH.quote(item.destination().orElse(""))).append(' ')
                    .append(SnippetShell.BASH.quote(item.body())).append('\n');
        }
        script.append("}\n");
        try {
            for (var resource : List.of("common.sh", "files.sh", "preset.sh", "coordinator.sh")) {
                try (var stream = SnippetInstallBundle.class.getResourceAsStream("install/" + resource)) {
                    if (stream == null) throw new IOException();
                    script.append(SnippetSourceFiles.read(stream)).append('\n');
                }
            }
        } catch (IOException ex) {
            throw new SnippetFailure("SNIPPET_INSTALL_RESOURCE", null, 0, "Restore the bundled application files and try again.");
        }
        return new SnippetInstallBundle(token, script.toString());
    }

    /** A single printable line without a submit key. Verify all decoded bytes before starting the script. */
    public String command() {
        var bytes = script.getBytes(StandardCharsets.UTF_8);
        final String digest;
        try {
            digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException unexpected) {
            throw new IllegalStateException(unexpected);
        }
        // Keep the temporary path in a shell variable for cleanup; cwd belongs to the operator.
        String loader = "set -eu; umask 077; d=$(mktemp -d) || exit 1; cleanup() { rm -f \"$d/bundle\"; rmdir \"$d\"; }; "
                + "trap cleanup 0; trap 'exit 1' HUP INT TERM; "
                + "base64 -d >\"$d/bundle\" && (cd \"$d\" && printf '%s  bundle\\n' " + digest + " | sha256sum -c --status -) "
                + "|| { printf '%s\\n' 'Incomplete launch or missing decoder. Use the prepared script file.' >&2; exit 1; }; "
                + "sh \"$d/bundle\" </dev/tty";
        return "printf '%s' '" + Base64.getEncoder().encodeToString(bytes) + "' | "
                + SnippetShell.GENERIC.prepareCommand(loader);
    }

    @Override public String toString() { return "Prepared snippet installation"; }
}
