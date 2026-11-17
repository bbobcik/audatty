package cz.auderis.audatty.app.gui.editor;

import cz.auderis.audatty.settings.ShellTimeoutSettings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;

/** Bundled templates for an explicitly selected interactive server shell. */
public final class ServerSnippets {
    public enum Shell {
        BASH("Bash"), ZSH("Zsh"), FISH("fish");
        private final String label;
        Shell(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    public enum Task {
        SHELL_INTEGRATION("Enable AudaTTY Shell Integration"),
        SHELL_TIMEOUT("Set Up Shell Timeout"),
        TMUX_TIMEOUT("Install tmux Timeout Companion"),
        ANSI_PROMPT("Apply Color Prompt Preset"),
        PUBLIC_KEY("Install SSH Public Key"),
        SUDO_ASKPASS("Enable sudo Askpass");
        private final String label;
        Task(String label) { this.label = label; }
        @Override public String toString() { return label; }
    }

    private ServerSnippets() {}

    public static String desktopSudoActivation(cz.auderis.audatty.ssh.SshSudoCompanion.Activation activation) {
        String helper = quotePosix(activation.askpassPath());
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
        String extension = shell.name().toLowerCase(Locale.ROOT);
        return switch (task) {
            case PUBLIC_KEY -> {
                if (publicKey == null || publicKey.isBlank()) throw new IOException("Select an OpenSSH .pub file.");
                String body = expand(load("public-key.sh"), Map.of("PUBLIC_KEY", quotePosix(publicKey)));
                yield shell == Shell.FISH ? "command sh -c " + quoteFish(body) + "\n" : body;
            }
            case SHELL_INTEGRATION -> {
                String template = load("integration." + extension);
                yield shell == Shell.FISH ? template
                        : expand(template, Map.of("DIRECTORY_HOOK", load("integration-cwd.sh").indent(4).stripTrailing()));
            }
            case SHELL_TIMEOUT -> {
                if (shell != Shell.BASH) throw new IOException("Choose Bash for the Shell Timeout snippet.");
                yield expand(load("timeout.bash"), Map.of("ACTION", quotePosix(timeout.action()),
                        "HOLD_SECONDS", Integer.toString(timeout.holdSeconds())));
            }
            case TMUX_TIMEOUT -> {
                if (shell != Shell.BASH) throw new IOException("Choose Bash for the tmux Timeout Companion.");
                yield expand(load("tmux-timeout.sh"), Map.of("COMPANION", load("tmux-timeout.py").stripTrailing()));
            }
            case ANSI_PROMPT -> load("prompt." + extension);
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
