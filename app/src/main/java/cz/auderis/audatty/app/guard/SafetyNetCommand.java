package cz.auderis.audatty.app.guard;

import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;

/**
 * The command that starts a safety net. The operator reads it before it is sent.
 * Every argument is in single quotes and holds nothing that Bash, Zsh or fish would read differently there.
 *
 * @param id random, and not a secret
 * @param text one shell command over several lines
 * @param restoreByHand the command to write down, for the console
 */
public record SafetyNetCommand(String id, String text, String restoreByHand) {
    /** How the command gets root rights. */
    public enum Elevation {
        SUDO("sudo "), DOAS("doas "), ROOT("");

        private final String prefix;

        Elevation(String prefix) {
            this.prefix = prefix;
        }

        /** The command as root would run it. */
        public String command(String text) {
            return prefix + text;
        }

        @Override
        public String toString() {
            return this == ROOT ? "root (already)" : prefix.strip();
        }
    }

    public enum Kind {
        SSH_SERVER("ssh", "ssh-server.sh", "SSH server");

        private final String code;
        private final String script;
        private final String label;

        Kind(String code, String script, String label) {
            this.code = code;
            this.script = script;
            this.label = label;
        }

        /** The kind of change, as the server and the logs name it. */
        public String code() { return code; }

        @Override
        public String toString() { return label; }
    }

    public static SafetyNetCommand create(Kind kind, Elevation elevation, String account, Duration countdown,
                                          SecureRandom random) {
        if (account.isEmpty() || account.chars().anyMatch(c -> c == '\'' || c == '\\' || Character.isISOControl(c))) {
            throw new IllegalArgumentException("The account name cannot be passed to every shell unchanged");
        }
        var bytes = new byte[16];
        random.nextBytes(bytes);
        var id = HexFormat.of().formatHex(bytes);
        var text = elevation.command("sh -c 'f=$(mktemp) || exit 1; printf %s \"$1\" > \"$f\"; shift; sh \"$f\" \"$@\"; "
                + "r=$?; rm -f \"$f\"; exit $r' audatty-guard '" + GuardScripts.server(kind.script) + "' arm " + id + " "
                + kind.code + " " + countdown.toSeconds() + " '" + account + "'");
        return new SafetyNetCommand(id, text,
                elevation.command("sh /var/lib/audatty-guard/" + id + "/restore.sh"));
    }
}
