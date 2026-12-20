package cz.auderis.audatty.app.session;

import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.ssh.SshTmuxTimeout;
import cz.auderis.audatty.terminal.core.ShellTimeoutSignal;

import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** EDT-owned prompt state for one SSH connection attempt. */
public final class ShellTimeout {
    private static final int MAX_PANES = 128;
    private static final int HOLD_LEAD_SECONDS = 10;
    private final Map<Pane, Prompt> prompts = new LinkedHashMap<>();
    private final Set<Pane> tmuxAutomaticConsumed = new HashSet<>();
    private boolean automaticConsumed;
    private long unidentifiedTmuxHoldUntil;

    private record Pane(String server, String id) {
        static Pane of(ShellTimeoutSignal signal) {
            return new Pane(signal.tmuxServer(), signal.pane());
        }
    }

    private static final class Prompt {
        private final ShellTimeoutSignal signal;
        private final long receivedAt;
        private boolean left;
        private boolean acknowledged;
        private boolean attempted;
        private boolean armed;
        private boolean expiredReported;
        private long holdStartedAt;
        private long heldUntil;

        private Prompt(ShellTimeoutSignal signal, long receivedAt) {
            this.signal = signal;
            this.receivedAt = receivedAt;
        }

        private long remaining(long now, ShellTimeoutSettings policy) {
            int seconds = policy.source() == ShellTimeoutSettings.Source.FIXED
                    ? policy.fixedSeconds() : signal.seconds();
            return left || seconds <= 0 ? 0 : Math.max(0, receivedAt + seconds - now);
        }
    }

    public enum Protection { NONE, ARMED, ACKNOWLEDGED }

    public record Countdown(String pane, String text, Protection protection) {
    }

    public record Warning(List<Countdown> panes) {
        public String text() {
            return panes.getFirst().text();
        }

        public Protection protection() {
            return panes.getFirst().protection();
        }
    }

    boolean receive(ShellTimeoutSignal signal, long now, ShellTimeoutSettings policy) {
        var pane = Pane.of(signal);
        var previous = prompts.get(pane);
        if (signal.kind() == ShellTimeoutSignal.Kind.LEAVE) {
            if (previous != null && matches(previous.signal, signal)) previous.left = true;
            return false;
        }
        if (!signal.direct() && signal.kind() == ShellTimeoutSignal.Kind.STARTED) {
            if (previous != null) {
                long duration = signal.version() == 2 ? signal.holdSeconds() : previous.signal.holdSeconds();
                if (markHeld(signal, now, duration)) unidentifiedTmuxHoldUntil = 0;
            }
            return false;
        }
        if (signal.kind() != ShellTimeoutSignal.Kind.PROMPT) return false;
        if (previous != null && previous.signal.shell().equals(signal.shell())
                && previous.signal.prompt() >= signal.prompt()) return false;
        if (previous == null && prompts.size() == MAX_PANES) {
            prompts.values().removeIf(prompt -> prompt.heldUntil <= now && prompt.remaining(now, policy) == 0);
            tmuxAutomaticConsumed.retainAll(prompts.keySet());
            if (prompts.size() == MAX_PANES) return false;
        }
        prompts.put(pane, new Prompt(signal, now));
        if (!signal.direct()) unidentifiedTmuxHoldUntil = 0;
        return true;
    }

    boolean markHeld(ShellTimeoutSignal signal, long now, long duration) {
        var prompt = prompts.get(Pane.of(signal));
        if (prompt == null || !matches(prompt.signal, signal)
                || duration <= 0 || prompt.heldUntil > 0) return false;
        prompt.left = true;
        prompt.holdStartedAt = now;
        prompt.heldUntil = heldUntil(now, duration);
        return true;
    }

    void markUnidentifiedTmuxHold(long requestedAt, long duration, long now) {
        boolean paneReported = prompts.values().stream().anyMatch(prompt -> !prompt.signal.direct()
                && prompt.heldUntil > now && prompt.holdStartedAt >= requestedAt);
        if (!paneReported) {
            unidentifiedTmuxHoldUntil = heldUntil(now, duration);
        }
    }

    private static long heldUntil(long now, long duration) {
        return now > Long.MAX_VALUE - duration ? Long.MAX_VALUE : now + duration;
    }

    boolean held(long now) {
        return unidentifiedTmuxHoldUntil > now || prompts.values().stream().anyMatch(prompt -> prompt.heldUntil > now);
    }

    Warning warning(long now, ShellTimeoutSettings policy) {
        return warning(now, policy, true);
    }

    Warning warning(long now, ShellTimeoutSettings policy, boolean includeDirect) {
        var panes = prompts.values().stream()
                .filter(prompt -> includeDirect || !prompt.signal.direct())
                .filter(prompt -> isWarning(prompt, now, policy))
                .sorted(Comparator.comparingLong(prompt -> prompt.remaining(now, policy)))
                .map(prompt -> new Countdown(prompt.signal.pane(), format(prompt.remaining(now, policy)), protection(prompt, policy)))
                .toList();
        return panes.isEmpty() ? null : new Warning(panes);
    }

    public static String describe(Warning warning) {
        return warning.panes().stream()
                .map(pane -> ("-".equals(pane.pane()) ? "Shell timeout" : "Pane " + pane.pane()) + " in " + pane.text()
                        + switch (pane.protection()) {
                            case ARMED -> " · Automatic hold pending";
                            case ACKNOWLEDGED -> " · Warning acknowledged by keyboard input";
                            case NONE -> "";
                        })
                .collect(java.util.stream.Collectors.joining(" · "));
    }

    private Protection protection(Prompt prompt, ShellTimeoutSettings policy) {
        if (!matchesAction(prompt.signal, policy)) return Protection.NONE;
        boolean automatic = policy.hold() != ShellTimeoutSettings.Hold.OFF;
        if (prompt.signal.direct()) {
            if (!automatic) return Protection.NONE;
            if (prompt.acknowledged) return Protection.ACKNOWLEDGED;
            return prompt.attempted || automaticConsumed ? Protection.NONE : Protection.ARMED;
        }
        if (!policy.protectDetachedTmux()) return Protection.NONE;
        if (prompt.acknowledged) return Protection.ACKNOWLEDGED;
        return prompt.armed || automatic && !prompt.attempted && mayArm(prompt.signal) ? Protection.ARMED : Protection.NONE;
    }

    public static String describeArmed(long panes) {
        return "Detached hold armed for " + panes + (panes == 1 ? " tmux pane" : " tmux panes");
    }

    boolean acknowledgeDirect(long now, ShellTimeoutSettings policy) {
        automaticConsumed = false;
        var prompt = directPrompt();
        if (prompt == null || prompt.acknowledged || !isWarning(prompt, now, policy)) return false;
        prompt.acknowledged = true;
        return true;
    }

    void recordTmuxActivity() {
        tmuxAutomaticConsumed.clear();
    }

    ShellTimeoutSignal candidate(long now, ShellTimeoutSettings policy, boolean displayAsleep) {
        var prompt = directPrompt();
        if (prompt == null || prompt.acknowledged || prompt.attempted || automaticConsumed
                || policy.hold() == ShellTimeoutSettings.Hold.OFF
                || policy.hold() == ShellTimeoutSettings.Hold.ON_DISPLAY_SLEEP && !displayAsleep) return null;
        var remaining = prompt.remaining(now, policy);
        return remaining > 0 && (remaining <= holdLead(policy) || policy.hold() == ShellTimeoutSettings.Hold.ON_DISPLAY_SLEEP)
                ? manualCandidate(now, policy) : null;
    }

    ShellTimeoutSignal manualCandidate(long now, ShellTimeoutSettings policy) {
        var prompt = directPrompt();
        if (prompt == null || prompt.left || !matchesAction(prompt.signal, policy)) return null;
        if ((policy.source() == ShellTimeoutSettings.Source.FIXED || prompt.signal.seconds() > 0)
                && prompt.remaining(now, policy) == 0) return null;
        return prompt.signal;
    }

    String deadlineDiagnostic(ShellTimeoutSettings policy) {
        var prompt = directPrompt();
        if (prompt == null || prompt.left || policy.hold() == ShellTimeoutSettings.Hold.OFF
                || policy.source() != ShellTimeoutSettings.Source.FROM_SHELL || prompt.signal.seconds() > 0) return "";
        String state = prompt.signal.seconds() == 0 ? "disabled" : "unknown";
        return "Automatic hold unavailable. Bash timeout is " + state
                + ". Check TMOUT or choose Fixed estimate if you know the deadline.";
    }

    String directHoldMismatch(ShellTimeoutSettings policy) {
        var prompt = directPrompt();
        if (prompt == null || prompt.left || matchesAction(prompt.signal, policy)) return "";
        var signal = prompt.signal;
        if (signal.version() == 2 || signal.holdSeconds() == 0) {
            return "Bash is not accepting hold requests. Use an interactive Bash prompt with Emacs key bindings and the Shell Timeout snippet.";
        }
        String duration = signal.holdSeconds() == policy.holdSeconds() ? ""
                : " Bash reports a " + signal.holdSeconds() + "-second hold and this profile expects "
                        + policy.holdSeconds() + " seconds.";
        return "Legacy Shell Timeout snippet differs from this profile." + duration
                + (signal.action().equals(policy.action()) ? "" : " The hold action differs.")
                + " Review Set Up Shell Timeout, replace the old block in Bash startup, and reconnect.";
    }

    boolean takeMissedDirectHold(long now, ShellTimeoutSettings policy, boolean closing) {
        var prompt = directPrompt();
        if (prompt == null || prompt.left || prompt.expiredReported || prompt.attempted || prompt.acknowledged
                || automaticConsumed || policy.hold() != ShellTimeoutSettings.Hold.WHEN_UNATTENDED
                || !matchesAction(prompt.signal, policy)) return false;
        if (policy.source() == ShellTimeoutSettings.Source.FROM_SHELL && prompt.signal.seconds() <= 0) return false;
        if (prompt.remaining(now, policy) > (closing ? holdLead(policy) : 0)) return false;
        prompt.expiredReported = true;
        return true;
    }

    void markAttempted(ShellTimeoutSignal signal, boolean automatic) {
        var prompt = prompts.get(Pane.of(signal));
        if (prompt == null || !matches(prompt.signal, signal)) return;
        prompt.attempted = true;
        if (!automatic) return;
        if (signal.direct()) automaticConsumed = true;
        else tmuxAutomaticConsumed.add(Pane.of(signal));
    }

    void markArmed(ShellTimeoutSignal signal) {
        var prompt = prompts.get(Pane.of(signal));
        if (prompt != null && matches(prompt.signal, signal)) prompt.armed = true;
    }

    boolean mayArm(ShellTimeoutSignal signal) {
        return !tmuxAutomaticConsumed.contains(Pane.of(signal));
    }

    void markAcknowledged(SshTmuxTimeout.Prompt identity) {
        var prompt = prompts.get(new Pane(identity.server(), identity.pane()));
        if (prompt != null && prompt.signal.shell().equals(identity.shell()) && prompt.signal.prompt() == identity.serial()) {
            prompt.acknowledged = true;
            prompt.armed = false;
        }
    }

    long armedPanes(long now, ShellTimeoutSettings policy) {
        return prompts.values().stream().filter(prompt -> prompt.armed && prompt.remaining(now, policy) > 0).count();
    }

    void clearArmedPanes() {
        prompts.values().forEach(prompt -> prompt.armed = false);
    }

    ShellTimeoutSignal tmuxCandidate(long now, ShellTimeoutSettings policy, boolean asleep, boolean automatic) {
        if (!policy.protectDetachedTmux() || automatic && (policy.hold() == ShellTimeoutSettings.Hold.OFF
                || policy.hold() == ShellTimeoutSettings.Hold.ON_DISPLAY_SLEEP && !asleep)) return null;
        return prompts.values().stream()
                .filter(prompt -> !prompt.signal.direct() && !prompt.left && matchesAction(prompt.signal, policy))
                .filter(prompt -> prompt.remaining(now, policy) > 0
                        || !automatic && policy.source() == ShellTimeoutSettings.Source.FROM_SHELL && prompt.signal.seconds() <= 0)
                .filter(prompt -> !automatic || !prompt.acknowledged && !prompt.attempted
                        && mayArm(prompt.signal)
                        && (prompt.remaining(now, policy) <= holdLead(policy)
                            || policy.hold() == ShellTimeoutSettings.Hold.ON_DISPLAY_SLEEP))
                .min(Comparator.comparingLong(prompt -> prompt.remaining(now, policy)))
                .map(prompt -> prompt.signal).orElse(null);
    }

    static boolean matchesAction(ShellTimeoutSignal signal, ShellTimeoutSettings policy) {
        return signal.version() == 2 ? signal.acceptsHoldParameters()
                : signal.holdSeconds() == policy.holdSeconds() && signal.action().equals(policy.action());
    }

    private static int holdLead(ShellTimeoutSettings policy) {
        return Math.min(HOLD_LEAD_SECONDS, policy.warningSeconds());
    }

    void clear() {
        prompts.clear();
        unidentifiedTmuxHoldUntil = 0;
        automaticConsumed = false;
        tmuxAutomaticConsumed.clear();
    }

    private Prompt directPrompt() {
        return prompts.get(new Pane("-", "-"));
    }

    static boolean matches(ShellTimeoutSignal a, ShellTimeoutSignal b) {
        return a.version() == b.version() && Pane.of(a).equals(Pane.of(b))
                && a.shell().equals(b.shell()) && a.prompt() == b.prompt();
    }

    private static boolean isWarning(Prompt prompt, long now, ShellTimeoutSettings policy) {
        var remaining = prompt.remaining(now, policy);
        return remaining > 0 && remaining <= policy.warningSeconds();
    }

    private static String format(long seconds) {
        long rounded = (seconds + 4) / 5 * 5;
        return String.format(Locale.ROOT, "%02d:%02d", rounded / 60, rounded % 60);
    }
}
