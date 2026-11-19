package cz.auderis.audatty.terminal.core;

import java.util.Map;
import java.util.regex.Pattern;

/** Validates and decodes the private, advisory AudaTTY timeout protocol. */
public record ShellTimeoutSignal(Kind kind, String tmuxServer, String pane, String shell, long prompt,
                                 int seconds, long holdSeconds, String action, int version) {
    public ShellTimeoutSignal(Kind kind, String tmuxServer, String pane, String shell, long prompt,
                              int seconds, long holdSeconds, String action) {
        this(kind, tmuxServer, pane, shell, prompt, seconds, holdSeconds, action, 1);
    }

    public static final String OSC = "8247";
    public static final int UNKNOWN = -1;
    private static final Pattern TOKEN = Pattern.compile("[a-zA-Z0-9_-]{1,64}");
    private static final Pattern PANE = Pattern.compile("%[0-9]{1,10}");
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,10}");
    private static final Pattern DURATION = Pattern.compile("[1-9][0-9]{0,18}");
    private static final Pattern ACTION = Pattern.compile("[a-zA-Z_][a-zA-Z0-9_]{0,63}");

    public enum Kind { PROMPT, LEAVE, READY, REJECTED, STARTED }

    static TerminalSemanticEvent parse(String value, int bytes) {
        if (value.length() > 384) return null;
        String[] f = value.split(";", -1);
        if (f.length < 7 || !"audatty-timeout".equals(f[0]) || !("1".equals(f[1]) || "2".equals(f[1]))) return null;
        boolean requestParameters = "2".equals(f[1]);
        var kind = switch (f[2]) {
            case "prompt" -> Kind.PROMPT;
            case "leave" -> Kind.LEAVE;
            case "ready" -> Kind.READY;
            case "rejected" -> Kind.REJECTED;
            case "started" -> Kind.STARTED;
            default -> null;
        };
        if (kind == null || f.length != fieldCount(kind, requestParameters) || !TOKEN.matcher(f[5]).matches()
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
            if (!"-".equals(f[7]) && !NUMBER.matcher(f[7]).matches()) return null;
            timeout = "-".equals(f[7]) ? UNKNOWN : Long.parseLong(f[7]);
            if (timeout > Integer.MAX_VALUE) return null;
            if (requestParameters) {
                action = f[8];
                if (!("hold".equals(action) || "-".equals(action))) return null;
            } else {
                if (!NUMBER.matcher(f[8]).matches() || !("-".equals(f[9]) || ACTION.matcher(f[9]).matches())) return null;
                duration = Long.parseLong(f[8]);
                action = f[9];
                if (duration > 86_400 || (duration == 0) != "-".equals(action)) return null;
            }
        } else if (requestParameters && kind == Kind.STARTED) {
            if (!DURATION.matcher(f[7]).matches()) return null;
            try {
                duration = Long.parseLong(f[7]);
            } catch (NumberFormatException overflow) {
                return null;
            }
        }
        return new TerminalSemanticEvent(TerminalSemanticEventType.SHELL_TIMEOUT, TerminalStringControlKind.OSC, bytes,
                "AudaTTY shell timeout report", Map.of("kind", kind.name(), "server", f[3], "pane", f[4],
                        "shell", f[5], "prompt", f[6], "seconds", Long.toString(timeout),
                        "holdSeconds", Long.toString(duration), "action", action, "version", f[1]));
    }

    private static int fieldCount(Kind kind, boolean requestParameters) {
        if (kind == Kind.PROMPT) return requestParameters ? 9 : 10;
        return requestParameters && kind == Kind.STARTED ? 8 : 7;
    }

    public static ShellTimeoutSignal fromEvent(TerminalSemanticEvent event) {
        var attributes = event.attributes();
        return new ShellTimeoutSignal(Kind.valueOf(attributes.get("kind")), attributes.get("server"),
                attributes.get("pane"), attributes.get("shell"), Long.parseLong(attributes.get("prompt")),
                Integer.parseInt(attributes.get("seconds")), Long.parseLong(attributes.get("holdSeconds")),
                attributes.get("action"), Integer.parseInt(attributes.getOrDefault("version", "1")));
    }

    public boolean acceptsHoldParameters() {
        return version == 2 && "hold".equals(action);
    }

    public boolean direct() {
        return "-".equals(pane);
    }
}
