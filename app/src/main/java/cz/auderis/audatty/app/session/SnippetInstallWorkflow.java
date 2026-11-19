package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.snippets.*;
import cz.auderis.audatty.terminal.core.SnippetInstallSignal;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Clock;
import java.util.*;
import java.util.function.Consumer;

/** Explicit actions own dispatch; reports can only update the current review. */
public final class SnippetInstallWorkflow implements AutoCloseable {
    public enum State { EDITING, PREPARED, DISCOVERING, INSPECTING, REVIEWED, APPLYING, FINISHED, FAILED, EXPIRED, CLOSED }
    public record Snapshot(State state, SnippetInstallRequest request, StagedSnippetInstallReview.Snapshot review,
                           SnippetInstallPlan.Context discovered, boolean canInspect, boolean canApply,
                           SnippetInstallSession.PromptReadiness prompt, SnippetFailure issue) {
        @Override public String toString() { return "Snippet workflow " + state; }
    }
    private final SnippetInstallSession session;
    private final Clock clock;
    private final Consumer<Snapshot> changed;
    private final UUID run = UUID.randomUUID();
    private int revision;
    private State state = State.EDITING;
    private SnippetInstallRequest request;
    private SnippetInstallBundle bundle;
    private StagedSnippetInstallReview review;
    private SnippetInstallPlan.Context discovered;
    private SnippetFailure issue;

    public SnippetInstallWorkflow(SnippetInstallSession session, Clock clock, Consumer<Snapshot> changed) {
        this.session = session; this.clock = clock; this.changed = changed;
    }
    public synchronized Snapshot snapshot() {
        boolean available = state != State.CLOSED && session.isCurrent() && session.readyToSubmit();
        boolean running = running();
        return new Snapshot(state, request, review == null ? null : review.snapshot(), discovered,
                available && !running && request != null && state != State.FINISHED,
                available && state == State.REVIEWED && review != null && review.snapshot().plan() != null,
                session.promptReadiness(), issue);
    }
    public synchronized void prepare(SnippetInstallRequest captured) {
        if (running() || state == State.CLOSED) return;
        revoke(); request = Objects.requireNonNull(captured); state = State.PREPARED; publish();
    }
    public synchronized void edit() {
        if (state == State.CLOSED) return;
        revoke(); request = null; state = State.EDITING; publish();
    }
    public synchronized void detect(boolean promptAcknowledged) throws SnippetFailure {
        if (running() || state == State.CLOSED) return;
        revoke();
        var key = key(); var command = SnippetInstallBundle.discoveryCommand(key);
        review = new StagedSnippetInstallReview(key, SnippetInstallPlan.Phase.DISCOVERY, clock);
        state = State.DISCOVERING;
        dispatch(key, SnippetInstallPlan.Phase.DISCOVERY, command, promptAcknowledged);
    }
    public synchronized void inspect(boolean promptAcknowledged) throws SnippetFailure {
        if (!snapshot().canInspect()) return;
        revoke();
        var key = key();
        bundle = SnippetInstallBundle.prepare(key, request, Optional.ofNullable(discovered));
        var command = bundle.inspectCommand();
        review = new StagedSnippetInstallReview(key, clock, request);
        state = State.INSPECTING;
        dispatch(key, SnippetInstallPlan.Phase.INSPECT, command, promptAcknowledged);
    }
    public synchronized void apply(boolean promptAcknowledged) throws SnippetFailure {
        tick();
        if (!snapshot().canApply()) return;
        var plan = review.snapshot().plan();
        var command = bundle.applyCommand(plan);
        session.invalidate();
        review = new StagedSnippetInstallReview(plan.key(), SnippetInstallPlan.Phase.APPLY, clock, plan);
        state = State.APPLYING;
        dispatch(plan.key(), SnippetInstallPlan.Phase.APPLY, command, promptAcknowledged);
    }
    public synchronized void accept(SnippetInstallSignal signal) {
        if (state == State.CLOSED || review == null || !session.isCurrent() || !review.accept(signal)) return;
        var received = review.snapshot();
        if (received.state() == StagedSnippetInstallReview.State.FAILED) { state = State.FAILED; issue = received.issue(); }
        else if (received.state() == StagedSnippetInstallReview.State.REVIEWED) state = State.REVIEWED;
        else if (received.state() == StagedSnippetInstallReview.State.FINISHED) {
            if (state == State.DISCOVERING) { discovered = received.context(); state = request == null ? State.EDITING : State.PREPARED; }
            else state = State.FINISHED;
        }
        publish();
    }
    public synchronized void tick() {
        if (state == State.CLOSED) return;
        if (!session.isCurrent()) {
            if (review != null) review.disconnected();
            issue = new SnippetFailure("SNIPPET_INSTALL_UNCONFIRMED", null, 0,
                    "The connection changed. Close the wizard, check the target prompt, and inspect again.");
            state = State.FAILED; session.close();
        } else if (review != null) {
            review.tick(clock.instant());
            if (review.snapshot().state() == StagedSnippetInstallReview.State.EXPIRED) { state = State.EXPIRED; issue = review.snapshot().issue(); }
        }
        publish();
    }
    public synchronized void saveScript(Path path) throws SnippetFailure {
        if (request == null) return;
        var saved = SnippetInstallBundle.prepare(run, request.items()).script();
        try {
            var attrs = path.getFileSystem().supportedFileAttributeViews().contains("posix")
                    ? new java.nio.file.attribute.FileAttribute<?>[]{java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                    java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"))} : new java.nio.file.attribute.FileAttribute<?>[0];
            try (var channel = Files.newByteChannel(path, Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE), attrs)) {
                var bytes = java.nio.ByteBuffer.wrap(saved.getBytes(StandardCharsets.UTF_8));
                while (bytes.hasRemaining()) channel.write(bytes);
            }
        } catch (IOException failure) {
            throw new SnippetFailure("SNIPPET_INSTALL_SAVE_FAILED", path, 0, "Choose a new writable file and save the complete script again.");
        }
    }
    @Override public synchronized void close() { if (state == State.CLOSED) return; revoke(); state = State.CLOSED; session.close(); publish(); }
    private void revoke() { revision++; session.invalidate(); if (review != null) review.invalidate(); review = null; bundle = null; issue = null; }
    private SnippetInstallPlan.Key key() { return new SnippetInstallPlan.Key(run, revision); }
    private boolean running() { return state == State.DISCOVERING || state == State.INSPECTING || state == State.APPLYING; }
    private void dispatch(SnippetInstallPlan.Key key, SnippetInstallPlan.Phase phase, String command, boolean acknowledged) {
        publish();
        session.submit(key, phase, command, acknowledged).whenComplete((result, failure) -> completed(key, result, failure));
    }
    private synchronized void completed(SnippetInstallPlan.Key key, CommandReceipt.WriteDisposition disposition, Throwable failure) {
        if (state == State.CLOSED || key.revision() != revision) return;
        if (failure != null || disposition != CommandReceipt.WriteDisposition.SENT) {
            if (review != null) review.invalidate();
            state = State.FAILED;
            issue = new SnippetFailure(disposition == CommandReceipt.WriteDisposition.NOT_SENT ? "SNIPPET_INSTALL_NOT_SENT" : "SNIPPET_INSTALL_UNCONFIRMED",
                    null, 0, disposition == CommandReceipt.WriteDisposition.NOT_SENT
                    ? "The command was not sent. Check that the foreground shell is ready, then inspect again."
                    : "Delivery is unconfirmed. Check the target prompt and inspect again.");
            publish();
        }
    }
    private void publish() { changed.accept(snapshot()); }
}
