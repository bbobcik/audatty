package cz.auderis.audatty.terminal.core;

import java.util.Map;
import java.util.regex.Pattern;

/** Validates and decodes the private, advisory AudaTTY timeout protocol. */
public record ShellTimeoutSignal(Kind kind, String tmuxServer, String pane, String shell, long prompt,
                                 int seconds, int holdSeconds, String action) {
    public static final String OSC = "8247";
    public static final int UNKNOWN = -1;
    private static final Pattern TOKEN = Pattern.compile("[a-zA-Z0-9_-]{1,64}");
    private static final Pattern PANE = Pattern.compile("%[0-9]{1,10}");
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,10}");
    private static final Pattern ACTION = Pattern.compile("[a-zA-Z_][a-zA-Z0-9_]{0,63}");

    public enum Kind { PROMPT, LEAVE, READY, REJECTED, STARTED }

    static TerminalSemanticEvent parse(String value, int bytes) {
        if (value.length() > 384) return null;
        String[] f = value.split(";", -1);
        if (f.length < 7 || !"audatty-timeout".equals(f[0]) || !"1".equals(f[1])) return null;
        var kind = switch (f[2]) {
            case "prompt" -> Kind.PROMPT;
            case "leave" -> Kind.LEAVE;
            case "ready" -> Kind.READY;
            case "rejected" -> Kind.REJECTED;
            case "started" -> Kind.STARTED;
            default -> null;
        };
        if (kind == null || f.length != (kind == Kind.PROMPT ? 10 : 7) || !TOKEN.matcher(f[5]).matches()
                || !NUMBER.matcher(f[6]).matches()) return null;
        boolean direct = "-".equals(f[3]) && "-".equals(f[4]);
        if (!direct && (!TOKEN.matcher(f[3]).matches() || "-".equals(f[3]) || !PANE.matcher(f[4]).matches())) {
            return null;
        }
        long prompt = Long.parseLong(f[6]);
        if (prompt < 1) return null;
        long timeout = UNKNOWN;
        long duration = 0;
        String action = "-";
        if (kind == Kind.PROMPT) {
            if (!"-".equals(f[7]) && !NUMBER.matcher(f[7]).matches() || !NUMBER.matcher(f[8]).matches()
                    || !("-".equals(f[9]) || ACTION.matcher(f[9]).matches())) return null;
            timeout = "-".equals(f[7]) ? UNKNOWN : Long.parseLong(f[7]);
            duration = Long.parseLong(f[8]);
            action = f[9];
            if (timeout > Integer.MAX_VALUE || duration > 86_400 || (duration == 0) != "-".equals(action)) return null;
        }
        return new TerminalSemanticEvent(TerminalSemanticEventType.SHELL_TIMEOUT, TerminalStringControlKind.OSC, bytes,
                "AudaTTY shell timeout report", Map.of("kind", kind.name(), "server", f[3], "pane", f[4],
                        "shell", f[5], "prompt", f[6], "seconds", Long.toString(timeout),
                        "holdSeconds", Long.toString(duration), "action", action));
    }

    public static ShellTimeoutSignal fromEvent(TerminalSemanticEvent event) {
        var attributes = event.attributes();
        return new ShellTimeoutSignal(Kind.valueOf(attributes.get("kind")), attributes.get("server"),
                attributes.get("pane"), attributes.get("shell"), Long.parseLong(attributes.get("prompt")),
                Integer.parseInt(attributes.get("seconds")), Integer.parseInt(attributes.get("holdSeconds")),
                attributes.get("action"));
    }

    public boolean direct() {
        return "-".equals(pane);
    }
}
