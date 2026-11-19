package cz.auderis.audatty.app.snippets;

import cz.auderis.audatty.terminal.core.SnippetInstallSignal;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/** Ordered, receive-only view of one operator-started selection. Owned by the EDT. */
public final class SnippetInstallReview {
    private enum Stage { WAITING, INSPECTING, REVIEWED, APPLYING, FINISHED }
    private final String run;
    private final int count;
    private final StringBuilder report = new StringBuilder();
    private final Set<String> effects = new HashSet<>();
    private final Set<String> completedEffects = new HashSet<>();
    private final Set<Integer> inspected = new HashSet<>(), results = new HashSet<>();
    private int next = 1;
    private int metadataBytes;
    private Stage stage = Stage.WAITING;
    private SnippetFailure issue;
    private boolean confirmedEnd;

    public SnippetInstallReview(String run, int count) { this.run = run; this.count = count; }
    public String text() { return report.toString(); }
    public SnippetFailure issue() { return issue; }
    public boolean finished() { return stage == Stage.FINISHED; }
    public boolean started() { return stage != Stage.WAITING; }
    public boolean awaitingOperator() { return stage == Stage.REVIEWED; }
    public boolean confirmedEnd() { return confirmedEnd; }
    public void disconnected() { if (!finished()) incomplete(); }

    public boolean accept(SnippetInstallSignal signal) {
        if (finished() || !run.equals(signal.run())) return false;
        if (signal.revision() != 1 || signal.sequence() != next || signal.item() > count) {
            incomplete();
            return true;
        }
        next++;
        var detail = signal.detail();
        int item = signal.item();
        if (detail instanceof SnippetInstallSignal.Failure failure) {
            confirmedEnd = true;
            finishWith("SNIPPET_INSTALL_" + failure.reason().toUpperCase(java.util.Locale.ROOT),
                    "Installation stopped (" + failure.reason() + "). Inspect the target again before retrying.");
        } else if (stage == Stage.WAITING && detail instanceof SnippetInstallSignal.Ready ready) {
            report.append("Foreground account: ").append(ready.account()).append('@').append(ready.host())
                    .append("\nHome: ").append(ready.home()).append("\nShell: ").append(ready.shell()).append('\n');
            stage = Stage.INSPECTING;
        } else if (stage == Stage.INSPECTING && detail instanceof SnippetInstallSignal.Effect effect) {
            metadataBytes += effect.path().getBytes(StandardCharsets.UTF_8).length + effect.summary().getBytes(StandardCharsets.UTF_8).length;
            if (!effects.add(item + "/" + effect.id()) || effects.size() > 256 || metadataBytes > 1_048_576) incomplete();
            else {
                inspected.add(item);
                report.append("\nItem ").append(item).append(" · ").append(effect.action()).append(" · ")
                        .append(effect.path()).append("\n").append(effect.summary()).append('\n');
            }
        } else if (stage == Stage.INSPECTING && detail == SnippetInstallSignal.Boundary.INSPECTED && inspected.size() == count) {
            stage = Stage.REVIEWED;
            report.append("\nReview complete. Confirm or cancel in the foreground terminal.\n");
        } else if (stage == Stage.REVIEWED && detail == SnippetInstallSignal.Boundary.CANCELLED) {
            confirmedEnd = true;
            report.append("\nCancelled before changes were applied.");
            stage = Stage.FINISHED;
        } else if (stage == Stage.REVIEWED && detail == SnippetInstallSignal.Boundary.APPLYING) {
            stage = Stage.APPLYING;
            report.append("\nConfirmed in the terminal.\n");
        } else if (stage == Stage.APPLYING && detail instanceof SnippetInstallSignal.EffectResult result
                && effects.contains(item + "/" + result.id()) && completedEffects.add(item + "/" + result.id())) {
            report.append("Item ").append(item).append(" · ").append(result.id()).append(" · ").append(result.outcome()).append('\n');
        } else if (stage == Stage.APPLYING && detail instanceof SnippetInstallSignal.Result result && results.add(item)) {
            report.append("Item ").append(item).append(" · ").append(result.outcome()).append('\n');
        } else if (stage == Stage.APPLYING && detail == SnippetInstallSignal.Boundary.END && results.size() == count) {
            confirmedEnd = true;
            stage = Stage.FINISHED;
            report.append("\nInstallation complete.");
        } else incomplete();
        return true;
    }

    private void incomplete() {
        finishWith("SNIPPET_INSTALL_UNCONFIRMED", "The installation result is unconfirmed. Inspect the target again before retrying.");
    }
    private void finishWith(String reason, String recovery) {
        issue = new SnippetFailure(reason, null, 0, recovery);
        report.append('\n').append(recovery);
        for (int i = 1; i <= count; i++) if (!results.contains(i)) report.append("\nItem ").append(i).append(" · unconfirmed");
        stage = Stage.FINISHED;
    }
}
