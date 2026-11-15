package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.ShellTimeoutSettings;
import cz.auderis.audatty.terminal.core.ShellTimeoutSignal;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** EDT-owned prompt state for one SSH connection attempt. */
final class ShellTimeout {
    private static final int MAX_PANES = 128;
    private static final int HOLD_LEAD_SECONDS = 5;
    private final Map<Pane, Prompt> prompts = new LinkedHashMap<>();
    private boolean automaticConsumed;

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

    record Countdown(String pane, String text) {
    }

    record Warning(List<Countdown> panes) {
        String text() {
            return panes.getFirst().text();
        }
    }

    void receive(ShellTimeoutSignal signal, long now, ShellTimeoutSettings policy) {
        var pane = Pane.of(signal);
        var previous = prompts.get(pane);
        if (signal.kind() == ShellTimeoutSignal.Kind.LEAVE) {
            if (previous != null && matches(previous.signal, signal)) previous.left = true;
            return;
        }
        if (signal.kind() != ShellTimeoutSignal.Kind.PROMPT) return;
        if (previous != null && previous.signal.shell().equals(signal.shell())
                && previous.signal.prompt() >= signal.prompt()) return;
        if (previous == null && prompts.size() == MAX_PANES) {
            prompts.entrySet().removeIf(entry -> entry.getValue().remaining(now, policy) == 0);
            if (prompts.size() == MAX_PANES) return;
        }
        prompts.put(pane, new Prompt(signal, now));
    }

    Warning warning(long now, ShellTimeoutSettings policy) {
        return warning(now, policy, true);
    }

    Warning warning(long now, ShellTimeoutSettings policy, boolean includeDirect) {
        var panes = prompts.values().stream()
                .filter(prompt -> includeDirect || !prompt.signal.direct())
                .filter(prompt -> isWarning(prompt, now, policy))
                .sorted(Comparator.comparingLong(prompt -> prompt.remaining(now, policy)))
                .map(prompt -> new Countdown(prompt.signal.pane(), format(prompt.remaining(now, policy))))
                .toList();
        return panes.isEmpty() ? null : new Warning(panes);
    }

    static String describe(Warning warning) {
        return warning.panes().stream()
                .map(pane -> ("-".equals(pane.pane()) ? "Shell timeout" : "Pane " + pane.pane()) + " in " + pane.text())
                .collect(java.util.stream.Collectors.joining(" · "));
    }

    void acknowledgeDirect(long now, ShellTimeoutSettings policy) {
        automaticConsumed = false;
        var prompt = directPrompt();
        if (prompt != null && isWarning(prompt, now, policy)) prompt.acknowledged = true;
    }

    ShellTimeoutSignal candidate(long now, ShellTimeoutSettings policy, boolean displayAsleep) {
        var prompt = directPrompt();
        if (prompt == null || prompt.acknowledged || prompt.attempted || automaticConsumed
                || policy.hold() == ShellTimeoutSettings.Hold.OFF
                || policy.hold() == ShellTimeoutSettings.Hold.ON_DISPLAY_SLEEP && !displayAsleep) return null;
        var remaining = prompt.remaining(now, policy);
        return remaining > 0 && (remaining <= HOLD_LEAD_SECONDS || policy.hold() == ShellTimeoutSettings.Hold.ON_DISPLAY_SLEEP)
                ? manualCandidate(now, policy) : null;
    }

    ShellTimeoutSignal manualCandidate(long now, ShellTimeoutSettings policy) {
        var prompt = directPrompt();
        if (prompt == null || prompt.left || prompt.signal.holdSeconds() != policy.holdSeconds()
                || !prompt.signal.action().equals(policy.action())) return null;
        if ((policy.source() == ShellTimeoutSettings.Source.FIXED || prompt.signal.seconds() > 0)
                && prompt.remaining(now, policy) == 0) return null;
        return prompt.signal;
    }

    void markAttempted(ShellTimeoutSignal signal) {
        var prompt = directPrompt();
        if (prompt != null && matches(prompt.signal, signal)) prompt.attempted = true;
        automaticConsumed = true;
    }

    void clear() {
        prompts.clear();
        automaticConsumed = false;
    }

    private Prompt directPrompt() {
        return prompts.get(new Pane("-", "-"));
    }

    static boolean matches(ShellTimeoutSignal a, ShellTimeoutSignal b) {
        return Pane.of(a).equals(Pane.of(b)) && a.shell().equals(b.shell()) && a.prompt() == b.prompt();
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
