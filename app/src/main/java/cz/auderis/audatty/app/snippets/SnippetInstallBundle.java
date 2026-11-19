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
import java.util.Optional;

/** Both operator-started launch methods use exactly the same UTF-8 script. */
public final class SnippetInstallBundle {
    private final String run;
    private final String script;
    private SnippetInstallPlan.Key stagedKey;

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
        return compose(runId, items, List.of("common.sh", "files.sh", "preset.sh", "publication.sh", "validate.sh", "coordinator.sh"));
    }

    public static SnippetInstallBundle prepare(SnippetInstallPlan.Key key, SnippetInstallRequest request,
                                               Optional<SnippetInstallPlan.Context> acknowledged) throws SnippetFailure {
        boolean discoveryRequired = request.items().stream().anyMatch(RenderedInstallItem::requiresForegroundDiscovery);
        if (discoveryRequired && acknowledged.isEmpty()) throw new SnippetFailure("SNIPPET_DISCOVERY_REQUIRED", null, 0,
                "Detect and review the foreground account before inspecting a custom installer.");
        String fingerprint = acknowledged.map(SnippetInstallPlan.Context::fingerprint).orElse("");
        if (!fingerprint.isEmpty() && !fingerprint.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Invalid context fingerprint");
        var prepared = compose(key.run(), request.items(), List.of("common.sh", "files.sh", "preset.sh", "context.sh", "manifest.sh", "publication.sh", "legacy.sh", "validate.sh", "staged.sh"));
        var configuration = new StringBuilder("#!/bin/sh\nrevision=").append(key.revision())
                .append("\nexpected_context='").append(fingerprint).append("'\nlegacy_catalog() {\n");
        for (var signature : SnippetLegacyCatalog.signatures()) configuration.append("printf '%s\\n' '")
                .append(signature.shell().directory()).append(';').append(signature.id()).append(';').append(signature.digest()).append("'\n");
        configuration.append("}\nlegacy_choices() {\n:");
        for (var choice : request.migrations()) configuration.append("\nlegacy_choose ")
                .append(SnippetShell.BASH.quote(choice.candidateId())).append(' ').append(choice.move()).append(' ')
                .append(choice.rename()).append(' ').append(choice.commentOut()).append(' ')
                .append(SnippetShell.BASH.quote(choice.directory().orElse(""))).append(' ')
                .append(SnippetShell.BASH.quote(choice.basename().orElse("")));
        configuration.append("\n}\n");
        var result = new SnippetInstallBundle(prepared.run, configuration + prepared.script.substring(10));
        result.stagedKey = key;
        return result;
    }

    private static SnippetInstallBundle compose(UUID runId, List<RenderedInstallItem> items, List<String> resources) throws SnippetFailure {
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
                    .append(SnippetShell.BASH.quote(item.body())).append(' ')
                    .append(item.source() == SnippetLibrary.Source.BUILT_IN && !item.requiresForegroundDiscovery()).append('\n');
        }
        script.append("}\n");
        try {
            for (var resource : resources) {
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

    public static String discoveryCommand(SnippetInstallPlan.Key key) throws SnippetFailure {
        String code = "run=" + key.token() + "; revision=" + key.revision() + "; AUDATTY_CALLER_PID=$PPID; export AUDATTY_CALLER_PID;\n"
                + resource("context.sh") + "\ndiscovery_main\n";
        return foregroundCommand(code);
    }

    public String inspectCommand() throws SnippetFailure { return stagedCommand("inspect", ""); }

    public String applyCommand(SnippetInstallPlan plan) throws SnippetFailure {
        if (!plan.key().equals(stagedKey) || !plan.digest().matches("[0-9a-f]{64}")) throw new IllegalArgumentException("Mismatched review");
        return stagedCommand("apply", plan.digest());
    }

    private String stagedCommand(String phase, String digest) throws SnippetFailure {
        if (stagedKey == null) throw new IllegalStateException("No staged selection");
        String payload = phase.equals("inspect") ? Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_8)) : "";
        String code = "run=" + run + "; revision=" + stagedKey.revision() + "; phase=" + phase + "; approved='" + digest
                + "'; runner_digest=" + SnippetInstallManifest.digest(script.getBytes(StandardCharsets.UTF_8))
                + "; payload='" + payload + "'; AUDATTY_CALLER_PID=$PPID; export AUDATTY_CALLER_PID;\n" + resource("launcher.sh");
        return foregroundCommand(code);
    }

    private static String foregroundCommand(String code) throws SnippetFailure {
        // Quoted argument expansion works in Bash, Zsh and fish and captures non-exported ZDOTDIR.
        String envelope = "if [ -n \"${1:-}\" ]; then ZDOTDIR=$1; export ZDOTDIR; fi; "
                + "if [ -n \"${2:-}\" ]; then XDG_CONFIG_HOME=$2; export XDG_CONFIG_HOME; fi;\n" + code;
        if (envelope.getBytes(StandardCharsets.UTF_8).length > 120 * 1024) throw new SnippetFailure("SNIPPET_INSTALL_TOO_LARGE", null, 0,
                "This selection exceeds the safe foreground command size. Use Save script file for manual delivery.");
        return SnippetShell.GENERIC.prepareCommand(envelope) + " audatty \"$ZDOTDIR\" \"$XDG_CONFIG_HOME\"";
    }

    private static String resource(String name) throws SnippetFailure {
        try (var stream = SnippetInstallBundle.class.getResourceAsStream("install/" + name)) {
            if (stream == null) throw new IOException();
            return SnippetSourceFiles.read(stream);
        } catch (IOException missing) {
            throw new SnippetFailure("SNIPPET_INSTALL_RESOURCE", null, 0, "Restore the bundled application files and try again.");
        }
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
