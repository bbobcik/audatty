package cz.auderis.audatty.ssh;

import java.util.Locale;
import java.util.regex.Pattern;

/** Fixed commands for the optional timeout companion on the session's authenticated host. */
public final class SshTmuxTimeout {
    private static final String COMMAND = "exec \"$HOME/.local/bin/audatty-tmux-timeout\" ";
    private static final Pattern TOKEN = Pattern.compile("[a-zA-Z0-9_-]{1,64}");
    private static final Pattern ACTION = Pattern.compile("[a-zA-Z_][a-zA-Z0-9_]{0,63}");
    private static final Pattern PANE = Pattern.compile("%[0-9]{1,10}");
    private static final Pattern NONCE = Pattern.compile("[0-9a-f]{24}");
    private static final Pattern GENERATION = Pattern.compile("[0-9a-f]{32}");
    private static final String PREFIX = "audatty-timeout-1 ";

    private SshTmuxTimeout() {}

    public record Prompt(String server, String pane, String shell, long serial) {
        public Prompt {
            if (!server.matches("tmux-[0-9]{1,10}") || !PANE.matcher(pane).matches()
                    || !TOKEN.matcher(shell).matches() || serial < 1 || serial > 9_999_999_999L) {
                throw new IllegalArgumentException("Invalid tmux prompt identity");
            }
        }
    }

    public static final class Request {
        private final String arguments;

        private Request(String arguments) {
            this.arguments = arguments;
        }

        String command() {
            return COMMAND + arguments;
        }
    }

    public enum Status {
        ARMED, ACKNOWLEDGED, READY, STARTED, DECLINED, EXPIRED, CANCELLED, PROMPT_CHANGED, CLIENT_PRESENT, REJECTED, UNAVAILABLE
    }

    public record Response(Status status, Prompt prompt, String nonce) {
        public static Response unavailable() {
            return new Response(Status.UNAVAILABLE, null, null);
        }
    }

    public static Request arm(String generation, Prompt prompt, int fixedSeconds, int holdSeconds, String action) {
        if (fixedSeconds < 0 || fixedSeconds > 86_400) throw new IllegalArgumentException("Invalid timeout");
        return new Request("arm " + generation(generation) + " " + prompt.server() + " " + prompt.pane() + " " + prompt.shell() + " "
                + prompt.serial() + " " + fixedSeconds + " " + actionArguments(holdSeconds, action));
    }

    public static Request acknowledge(int warningSeconds, int fixedSeconds) {
        if (warningSeconds < 1 || warningSeconds > 86_400 || fixedSeconds < 0 || fixedSeconds > 86_400) {
            throw new IllegalArgumentException("Invalid warning or timeout duration");
        }
        return new Request("ack " + warningSeconds + " " + fixedSeconds);
    }

    public static Request cancel(String generation) {
        return new Request("cancel " + generation(generation));
    }

    private static String generation(String value) {
        if (!GENERATION.matcher(value).matches()) throw new IllegalArgumentException("Invalid tmux lease generation");
        return value;
    }

    public static Request hold(Prompt prompt, int seconds, String action) {
        return new Request("prepare " + prompt.server() + " " + prompt.pane() + " " + prompt.shell() + " "
                + prompt.serial() + " " + actionArguments(seconds, action));
    }

    public static Request holdActive(int seconds, String action) {
        return new Request("prepare_active " + actionArguments(seconds, action));
    }

    public static Request commitHold(String nonce) {
        if (!NONCE.matcher(nonce).matches()) throw new IllegalArgumentException("Invalid tmux hold nonce");
        return new Request("commit " + nonce);
    }

    private static String actionArguments(int seconds, String action) {
        if (seconds < 1 || seconds > 86_400 || !ACTION.matcher(action).matches()) {
            throw new IllegalArgumentException("Invalid tmux hold settings");
        }
        return seconds + " " + action;
    }

    static Response decode(String output) {
        String line = output.strip();
        if (!line.startsWith(PREFIX)) return Response.unavailable();
        String[] fields = line.substring(PREFIX.length()).split(" ", -1);
        try {
            var status = Status.valueOf(fields[0].toUpperCase(Locale.ROOT));
            if (status == Status.READY) return fields.length == 2 && NONCE.matcher(fields[1]).matches()
                    ? new Response(status, null, fields[1]) : Response.unavailable();
            if (status != Status.ACKNOWLEDGED) return fields.length == 1 ? new Response(status, null, null) : Response.unavailable();
            return fields.length == 5
                    ? new Response(status, new Prompt(fields[1], fields[2], fields[3], Long.parseLong(fields[4])), null)
                    : Response.unavailable();
        } catch (IllegalArgumentException failure) {
            return Response.unavailable();
        }
    }
}
