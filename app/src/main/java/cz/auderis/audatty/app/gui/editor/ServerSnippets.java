package cz.auderis.audatty.app.gui.editor;

import cz.auderis.audatty.app.diagnostics.PlatformNotice;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.app.snippets.SnippetEnv;
import cz.auderis.audatty.app.snippets.SnippetExpressions;
import cz.auderis.audatty.app.snippets.SnippetFailure;
import cz.auderis.audatty.app.snippets.SnippetLibrary;
import cz.auderis.audatty.app.snippets.SnippetShell;
import cz.auderis.audatty.app.snippets.RenderedInstallItem;
import cz.auderis.audatty.app.snippets.SnippetInstallSpec;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/** Bundled templates for an explicitly selected interactive server shell. */
public final class ServerSnippets {
    public enum Shell {
        BASH("Bash"), ZSH("Zsh"), FISH("fish");
        private final String label;
        Shell(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public enum Task {
        SHELL_INTEGRATION("shell-integration"), SHELL_TIMEOUT("timeout"), TMUX_TIMEOUT("tmux-timeout"),
        ANSI_PROMPT("color-prompt"), PUBLIC_KEY("public-key"), SUDO_ASKPASS("sudo-askpass");
        private final String id;
        Task(String id) { this.id = id; }
        public String id() { return id; }
    }

    public static final Set<String> BUILT_INS = Set.of("audatty_app_name", "audatty_version", "audatty_shell",
            "audatty_connection_name", "audatty_host", "audatty_port", "audatty_username", "audatty_environment");

    public record Context(ShellTimeoutSettings timeout, Map<String, String> builtIns,
                          Function<Map<String, String>, Map<String, String>> resolveVariables, PlatformNotice platform) {
        public Context { builtIns = Map.copyOf(builtIns); }

        /** A context without a platform. */
        public Context(ShellTimeoutSettings timeout, Map<String, String> builtIns,
                       Function<Map<String, String>, Map<String, String>> resolveVariables) {
            this(timeout, builtIns, resolveVariables, PlatformNotice.NONE);
        }
    }

    private ServerSnippets() {}

    public static String desktopSudoActivation(cz.auderis.audatty.ssh.SshSudoCompanion.Activation activation) {
        String helper = SnippetShell.BASH.quote(activation.askpassPath());
        return """
                case "$(alias sudo 2>/dev/null)" in
                    "alias sudo='_audatty_desktop_sudo'"|"sudo=_audatty_desktop_sudo"|"sudo='_audatty_desktop_sudo'")
                        unalias sudo ;;
                esac
                if alias sudo >/dev/null 2>&1 || typeset -f sudo >/dev/null 2>&1; then
                    printf 'Desktop sudo setup skipped. This shell already customizes sudo.\n' >&2
                else
                    _audatty_desktop_sudo() (
                        audatty_arg_pending=false
                        for argument do
                            if "$audatty_arg_pending"; then audatty_arg_pending=false; continue; fi
                            case "$argument" in
                                --askpass|--stdin|--non-interactive) exec sudo "$@" ;;
                                --) break ;;
                                --user|--group|--host|--prompt|--chdir|--chroot|--role|--type|--close-from|--command-timeout|--other-user)
                                    audatty_arg_pending=true ;;
                                --*) ;;
                                -?*)
                                    flags=${argument#-}
                                    while [ -n "$flags" ]; do
                                        rest=${flags#?}
                                        case "${flags%%"$rest"}" in
                                            A|n|S) exec sudo "$@" ;;
                                            u|g|h|p|D|R|r|t|C|T|U)
                                                if [ -z "$rest" ]; then audatty_arg_pending=true; fi
                                                break ;;
                                        esac
                                        flags=$rest
                                    done ;;
                                *) break ;;
                            esac
                        done
                        helper="$HOME"/%1$s
                        if [ -O "$HOME/.audatty-sudo" ] && [ ! -L "$HOME/.audatty-sudo" ] && \
                           [ -O "$helper" ] && [ ! -L "$helper" ] && [ -x "$helper" ]; then
                            SUDO_ASKPASS="$helper" exec sudo -A "$@"
                        fi
                        exec sudo "$@"
                    )
                    alias sudo='_audatty_desktop_sudo'
                    printf 'Desktop sudo enabled for this shell. Undo with unalias sudo.\n'
                fi
                """.formatted(helper);
    }

    static String render(Task task, Shell shell, String publicKey) throws IOException {
        return render(task, shell, publicKey, ShellTimeoutSettings.defaults());
    }

    static String render(Task task, Shell shell, String publicKey, ShellTimeoutSettings timeout) throws IOException {
        var library = new SnippetLibrary(Path.of("."));
        var template = library.loadBuiltIn(new SnippetLibrary.Key(SnippetShell.valueOf(shell.name()), task.id()));
        return render(library, template, publicKey, new Context(timeout, Map.of(), dotenv -> dotenv));
    }

    public static String render(SnippetLibrary library, SnippetLibrary.Template template, String publicKey, Context context)
            throws SnippetFailure {
        String body = renderFile(library, template, publicKey, context);
        return template.key().shell().prepareCommand(body);
    }

    static String renderFile(SnippetLibrary library, SnippetLibrary.Template template, String publicKey, Context context)
            throws SnippetFailure {
        if (template.type().equals("none")) return template.body();
        var shell = template.key().shell();
        var values = new HashMap<>(context.resolveVariables().apply(SnippetEnv.load(library.profileDirectory(), template.localFile())));
        values.putAll(context.builtIns());
        values.put("audatty_shell", shell.directory());
        var fields = privateFields(template, publicKey, context.timeout());
        try {
            String body = SnippetExpressions.render(template.body(), template.sourcePath(), shell, values, BUILT_INS, fields);
            if (!Set.of("none", "variables").contains(template.type()) && java.util.regex.Pattern.compile("@@[A-Z_]+@@").matcher(body).find()) {
                throw new SnippetFailure("SNIPPET_UNRESOLVED_MARKER", template.sourcePath(), 0,
                        "Restore the snippet helpers or correct the unresolved private marker, then prepare again.");
            }
            return body;
        } catch (SnippetFailure failure) {
            throw template.withOriginalLine(failure);
        }
    }

    public static RenderedInstallItem renderForInstall(SnippetLibrary library, SnippetLibrary.Template template,
                                                       String publicKey, Context context, Optional<String> destination)
            throws SnippetFailure {
        var spec = template.installSpec();
        if (spec.kind() == SnippetInstallSpec.Kind.MANUAL_ONLY) {
            throw new SnippetFailure("SNIPPET_MANUAL_ONLY", template.sourcePath(), 0, "Open this snippet for manual review.");
        }
        if (spec.kind() == SnippetInstallSpec.Kind.INSTALLER) {
            String helper = switch (template.type()) {
                case "managed-config" -> template.body().contains("@@MANAGED_CONFIG@@") ? "managed-config" : null;
                case "public-key" -> template.body().contains("@@INSTALLER@@") ? "public-key" : null;
                default -> null;
            };
            if (helper != null && !template.assets().get(helper + ".sh").contains("# Audatty " + helper + " install contract v1")) {
                throw new SnippetFailure("SNIPPET_INSTALL_LEGACY_HELPER", template.assetPath(helper + ".sh"), 0,
                        "Update the local helper for two-phase installation or use manual review.");
            }
        }
        if (spec.kind() == SnippetInstallSpec.Kind.FILE && destination.filter(SnippetInstallSpec::validFilePath).isEmpty()) {
            throw new SnippetFailure("SNIPPET_DESTINATION_REQUIRED", template.sourcePath(), 0, "Enter an absolute or ~/ file path before inspection.");
        }
        if (spec.kind() == SnippetInstallSpec.Kind.INSTALLER && destination.isPresent()) {
            throw new SnippetFailure("SNIPPET_UNEXPECTED_DESTINATION", template.sourcePath(), 0, "Clear the file destination for this installer.");
        }
        var source = template.localFile() == null ? SnippetLibrary.Source.BUILT_IN : SnippetLibrary.Source.LOCAL;
        var provenance = new HashMap<>(template.assetSources());
        provenance.put("source", source);
        var digests = new HashMap<String, String>();
        template.assets().forEach((name, bytes) -> digests.put(name, cz.auderis.audatty.app.snippets.SnippetInstallManifest.digest(
                bytes.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        String body = renderFile(library, template, publicKey, context);
        digests.put("source", cz.auderis.audatty.app.snippets.SnippetInstallManifest.digest(body.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        return new RenderedInstallItem(template.key(), spec, source, body, destination, provenance, digests);
    }

    private static Map<String, String> privateFields(SnippetLibrary.Template template, String publicKey,
                                                     ShellTimeoutSettings timeout) throws SnippetFailure {
        var assets = template.assets();
        boolean fish = template.key().shell() == SnippetShell.FISH;
        return switch (template.type()) {
            case "managed-config" -> Map.of("MANAGED_CONFIG", assets.get("managed-config.sh").stripTrailing());
            case "public-key" -> {
                if (publicKey == null || publicKey.isBlank()) {
                    throw new SnippetFailure("SNIPPET_KEY_REQUIRED", null, 0, "Select a readable OpenSSH public-key file (.pub).");
                }
                String body = SnippetExpressions.renderPrivate(assets.get("public-key.sh"), template.assetPath("public-key.sh"),
                        Map.of("PUBLIC_KEY", SnippetShell.BASH.quote(publicKey)));
                yield Map.of("INSTALLER", fish ? SnippetShell.FISH.quote(body) : body.stripTrailing());
            }
            case "shell-integration" -> fish ? Map.of()
                    : Map.of("DIRECTORY_HOOK", assets.get("integration-cwd.sh").indent(4).stripTrailing());
            case "shell-timeout" -> Map.of("ACTION", SnippetShell.BASH.quote(timeout.action()),
                    "HOLD_SECONDS", Long.toString(timeout.holdSeconds()));
            case "tmux-timeout" -> Map.of("COMPANION", assets.get("tmux-timeout.py").stripTrailing());
            case "sudo-askpass" -> {
                String body = assets.get("sudo-body.sh").replace("@@SUDO_HELPER@@", assets.get("sudo-askpass.py").stripTrailing());
                yield Map.of("SUDO_BODY", fish ? SnippetShell.FISH.quote(body) : body.stripTrailing());
            }
            default -> Map.of();
        };
    }
}
