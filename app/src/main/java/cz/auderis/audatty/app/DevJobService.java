package cz.auderis.audatty.app;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import cz.auderis.audatty.app.mcp.AppMcpSessionRegistry;
import cz.auderis.audatty.app.mcp.DevJobAccess;
import cz.auderis.audatty.app.mcp.EvidenceText;
import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpDevJob.OpenRequest;
import cz.auderis.audatty.mcp.api.McpDevJob.Result;
import cz.auderis.audatty.mcp.api.McpDevJob.State;
import cz.auderis.audatty.ssh.ApacheMinaSshConnectionSetup;
import cz.auderis.audatty.ssh.SshClientFactory;
import cz.auderis.audatty.ssh.devjob.SshDevJobConnector;
import cz.auderis.audatty.ssh.devjob.SshDevJobProtocol;
import cz.auderis.audatty.ssh.hostkey.HostKeyPolicy;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Singleton
@Slf4j
final class DevJobService implements DevJobAccess {
    private static final Set<String> RECIPES = Set.of("fixture-prepare", "fixture-test");
    private final AppMcpSessionRegistry sessions;
    private final java.util.function.BiFunction<String, McpClientIdentity, AppMcpSessionRegistry.DevJobTarget> targets;
    private final ChannelFactory connector;
    private final java.util.function.BiConsumer<java.time.Duration, Runnable> schedule;

    @FunctionalInterface
    interface ChannelFactory {
        SshDevJobConnector.Channel open(cz.auderis.audatty.ssh.SshConnectionParameters parameters,
                                        String fingerprint, java.util.function.BooleanSupplier permitted) throws IOException;
    }
    private static final long RETENTION_NANOS = TimeUnit.MINUTES.toNanos(10);
    private final LinkedHashMap<String, Retained> receipts = new LinkedHashMap<>();
    private record Retained(Result result, long issuedAt, McpClientIdentity client,
                            AppMcpSessionRegistry.DevJobTarget target) {}
    private Instance active;
    private java.util.function.Consumer<String> operatorOpened = ignored -> {};

    @Inject
    DevJobService(AppMcpSessionRegistry sessions, SshClientFactory factory, HostKeyPolicy hostKeys) {
        this(sessions, sessions::devJobTarget, new SshDevJobConnector(new ApacheMinaSshConnectionSetup(factory, hostKeys))::open);
    }

    DevJobService(AppMcpSessionRegistry sessions,
                  java.util.function.BiFunction<String, McpClientIdentity, AppMcpSessionRegistry.DevJobTarget> targets,
                  ChannelFactory connector) {
        this(sessions, targets, connector,
                (delay, task) -> CompletableFuture.delayedExecutor(delay.toNanos(), TimeUnit.NANOSECONDS).execute(task));
    }

    DevJobService(AppMcpSessionRegistry sessions,
                  java.util.function.BiFunction<String, McpClientIdentity, AppMcpSessionRegistry.DevJobTarget> targets,
                  ChannelFactory connector, java.util.function.BiConsumer<java.time.Duration, Runnable> schedule) {
        this.sessions = sessions;
        this.targets = targets;
        this.connector = connector;
        this.schedule = schedule;
    }

    private void afterSeconds(int seconds, Runnable task) {
        schedule.accept(java.time.Duration.ofSeconds(seconds), task);
    }

    public synchronized Result open(OpenRequest request, McpClientIdentity client) {
        var target = targets.apply(request.sessionId(), client);
        String directory = request.relativeDirectory() == null ? "." : request.relativeDirectory();
        if (target == null) return unavailable("CAPABILITY_DENIED");
        if (!directory.matches("[A-Za-z0-9_. /-]{1,256}") || directory.startsWith("/")
                || java.util.Arrays.asList(directory.split("/")).contains("..")) {
            return unavailable("INVALID_WORKSPACE_DIRECTORY");
        }
        if (active != null && !active.closed) return unavailable("JOB_SESSION_BUSY");
        var instance = new Instance(target, client);
        instance.record(State.OPENING, "OPENING");
        active = instance;
        Thread.startVirtualThread(() -> observe(instance, directory));
        watchdog(instance);
        javax.swing.SwingUtilities.invokeLater(() -> operatorOpened.accept(instance.id));
        return instance.latest();
    }

    public synchronized Result run(String instanceId, String recipeId, McpClientIdentity client) {
        var instance = permitted(instanceId, client);
        if (instance == null) return unavailable("CAPABILITY_DENIED");
        if (recipeId == null || !RECIPES.contains(recipeId)) return unavailable("RECIPE_UNAVAILABLE");
        State state = instance.latest().state();
        if (instance.closed || instance.stopping || (state != State.READY && state != State.COMPLETED && state != State.BLOCKED)) {
            return unavailable("JOB_SESSION_BUSY");
        }
        instance.operation = id();
        instance.issuedAt = System.nanoTime();
        instance.stdout.setLength(0);
        instance.stderr.setLength(0);
        instance.exitStatus = null;
        instance.stdoutBytes = 0;
        instance.stderrBytes = 0;
        instance.stdoutTruncated = false;
        instance.stderrTruncated = false;
        instance.countsFinal = false;
        instance.runAdmitted = false;
        instance.started = false;
        instance.record(State.RUNNING, "DISPATCHING");
        String sessionId = instance.target.sessionId();
        sessions.registerWatch(sessionId, instance.operation,
                identity -> identity == instance.client && instance.target.permitted().getAsBoolean());
        var command = instance.request("RUN", recipeId, "");
        Thread.startVirtualThread(() -> send(instance, command));
        return instance.latest();
    }

    public synchronized Result status(String operationId, McpClientIdentity client) {
        expireReceipts();
        var entry = receipts.get(operationId);
        if (entry == null || entry.client() != client || !client.allowsControl()
                || !entry.target().receiptPermitted().getAsBoolean()) return unavailable("OPERATION_UNAVAILABLE");
        return entry.target().permitted().getAsBoolean() ? entry.result() : entry.result().withEvidence(null);
    }

    public synchronized Result stop(String instanceId, McpClientIdentity client) {
        var instance = permitted(instanceId, client);
        if (instance == null) return unavailable("CAPABILITY_DENIED");
        requestStop(instance);
        return instance.latest();
    }

    synchronized void setOperatorOpened(java.util.function.Consumer<String> listener) {
        operatorOpened = listener;
    }

    synchronized Preview operatorPreview(String instanceId) {
        if (active == null || !active.id.equals(instanceId) || active.latest().state() != State.COMPLETED
                || !active.target.permitted().getAsBoolean()) return null;
        var output = EvidenceText.bound(active.stdout + "\n[stderr]\n" + active.stderr);
        return new Preview(active.id, active.operation, output);
    }

    synchronized boolean approve(Preview preview) {
        if (active == null || !active.id.equals(preview.instanceId()) || !active.operation.equals(preview.operationId())
                || !active.target.permitted().getAsBoolean()) return false;
        var instance = active;
        var ref = new cz.auderis.audatty.mcp.api.McpCommandEvidence.Ref(instance.target.sessionId(), instance.operation, "");
        sessions.registerOperationEvidence(ref, instance.client, instance.target.permitted());
        var approved = sessions.approveEvidence(ref, preview.text(), instance.client, instance.exitStatus,
                instance.stdoutTruncated || instance.stderrTruncated || preview.text().getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                < (instance.stdout + "\n[stderr]\n" + instance.stderr).getBytes(java.nio.charset.StandardCharsets.UTF_8).length,
                "SSH_DEV_JOB_PROTOCOL", "HIGH", instance.completedAt);
        approved.ifPresent(reference -> {
            var previous = instance.latest();
            instance.latest = previous.withEvidence(reference);
            retain(instance, instance.latest);
        });
        return approved.isPresent();
    }

    record Preview(String instanceId, String operationId, String text) {}

    synchronized String operatorStatus(String instanceId) {
        return active == null || !active.id.equals(instanceId) ? "No dedicated development session."
                : active.target.parameters().host() + " · " + active.latest().reasonCode();
    }

    synchronized void operatorStop(String instanceId) {
        if (active != null && active.id.equals(instanceId)) requestStop(active);
    }

    private void requestStop(Instance instance) {
        requestStop(instance, "STOPPED");
    }

    private void requestStop(Instance instance, String reason) {
        if (instance.closed || instance.stopping) return;
        instance.stopping = true;
        instance.stopReason = reason;
        boolean running = instance.latest().state() == State.RUNNING && instance.runAdmitted;
        String stopId = running ? instance.operation : id();
        instance.stopOperation = stopId;
        var request = new SshDevJobProtocol.Request(SshDevJobProtocol.VERSION, instance.id, stopId, "STOP", "", "");
        if (instance.channel != null) Thread.startVirtualThread(() -> send(instance, request));
        afterSeconds(1, () -> lost(instance));
    }

    private Instance permitted(String id, McpClientIdentity client) {
        return active != null && active.id.equals(id) && active.client == client && client.allowsControl()
                && active.target.permitted().getAsBoolean() ? active : null;
    }

    private void observe(Instance instance, String directory) {
        try (var channel = connector.open(instance.target.parameters(), instance.target.fingerprint(),
                instance.target.permitted())) {
            synchronized (this) {
                if (instance.stopping || instance.closed) return;
                instance.channel = channel;
                afterSeconds(5, () -> {
                    synchronized (this) {
                        if (!instance.closed && instance.latest().state() == State.OPENING) {
                            requestStop(instance, "RUNNER_READY_TIMEOUT");
                        }
                    }
                });
            }
            channel.send(instance.request("HELLO", "", directory));
            while (accept(instance, channel.read())) {
                // Each complete frame is handled before reading the next one.
            }
        } catch (IOException | RuntimeException failure) {
            log.warn("Dedicated development channel ended instanceId={} reason=CHANNEL_UNAVAILABLE", instance.id);
        } finally {
            lost(instance);
        }
    }

    private synchronized boolean accept(Instance instance, SshDevJobProtocol.Event event) throws IOException {
        if (instance.closed) return false;
        if (!instance.target.permitted().getAsBoolean() && !instance.stopping) requestStop(instance, "AUTHORITY_LOST");
        if (event.version() != SshDevJobProtocol.VERSION || !instance.id.equals(event.instanceId())
                || event.sequence() != ++instance.sequence || event.kind() == null) {
            throw new IOException("Unexpected development job event");
        }
        if (event.kind() == SshDevJobProtocol.Kind.CANCELLED && instance.stopping
                && event.operationId().equals(instance.stopOperation)
                && !event.operationId().equals(instance.operation)) {
            return false;
        }
        if (!instance.operation.equals(event.operationId())) throw new IOException("Unexpected development job operation");
        State previous = instance.latest().state();
        switch (event.kind()) {
            case READY -> {
                if (previous != State.OPENING || instance.stopping) throw new IOException("Unexpected READY event");
                instance.record(State.READY, "READY");
            }
            case STARTED -> {
                if (previous != State.RUNNING || !instance.runAdmitted || instance.started) throw new IOException("Unexpected STARTED event");
                instance.started = true;
                instance.record(State.RUNNING, "STARTED");
            }
            case STDOUT, STDERR -> {
                if (previous != State.RUNNING || !instance.started || event.text() == null) throw new IOException("Unexpected output");
                instance.append(event.kind(), event.text());
            }
            case COMPLETED, BLOCKED, CANCELLED -> {
                if (previous != State.RUNNING || !instance.started || !event.hasFinalCounts()
                        || (event.kind() == SshDevJobProtocol.Kind.COMPLETED) != (event.exitStatus() != null)) {
                    throw new IOException("Invalid terminal development event");
                }
                if (event.kind() == SshDevJobProtocol.Kind.BLOCKED && !"UNSUPPORTED_INPUT".equals(event.cause())) {
                    throw new IOException("Invalid development blocker");
                }
                if (event.kind() == SshDevJobProtocol.Kind.CANCELLED && !instance.stopping
                        && !"DEADLINE_EXCEEDED".equals(event.cause())) throw new IOException("Unexpected cancellation");
                instance.stdoutBytes = event.stdoutBytes();
                instance.stderrBytes = event.stderrBytes();
                instance.stdoutTruncated |= event.stdoutTruncated();
                instance.stderrTruncated |= event.stderrTruncated();
                instance.countsFinal = true;
                instance.completedAt = java.time.Instant.now();
                switch (event.kind()) {
                    case COMPLETED -> {
                        instance.exitStatus = event.exitStatus();
                        instance.record(State.COMPLETED, event.exitStatus() == 0 ? "COMPLETED" : "COMMAND_FAILED");
                        publishWatch(instance, cz.auderis.audatty.mcp.api.McpWatch.Kind.COMPLETED, true);
                    }
                    case BLOCKED -> {
                        instance.record(State.BLOCKED, "BLOCKED_UNSUPPORTED_INPUT");
                        publishWatch(instance, cz.auderis.audatty.mcp.api.McpWatch.Kind.COMPLETED, false);
                    }
                    case CANCELLED -> {
                        instance.record(State.STOPPED, "DEADLINE_EXCEEDED".equals(event.cause())
                                ? "DEADLINE_EXCEEDED" : instance.stopReason);
                        publishWatch(instance, cz.auderis.audatty.mcp.api.McpWatch.Kind.CANCELLED, false);
                        instance.closed = true;
                        return false;
                    }
                    default -> throw new IllegalStateException("Expected terminal frame");
                }
            }
        }
        return true;
    }

    private void send(Instance instance, SshDevJobProtocol.Request request) {
        var channel = instance.channel;
        try {
            synchronized (channel) {
                if ("RUN".equals(request.kind())) {
                    synchronized (this) {
                        if (instance.closed || instance.stopping || !instance.target.permitted().getAsBoolean()) {
                            if (!instance.closed && !instance.stopping) requestStop(instance, "AUTHORITY_LOST");
                            return;
                        }
                        instance.runAdmitted = true;
                        afterSeconds(60, () -> {
                            synchronized (this) {
                                if (!instance.closed && instance.operation.equals(request.operationId())
                                        && instance.latest().state() == State.RUNNING) {
                                    requestStop(instance, "DEADLINE_EXCEEDED");
                                }
                            }
                        });
                    }
                }
                channel.send(request);
            }
        } catch (IOException | RuntimeException failure) {
            lost(instance);
        }
    }

    private void watchdog(Instance instance) {
        afterSeconds(1, () -> {
            synchronized (this) {
                if (instance.closed) return;
                if (!instance.target.permitted().getAsBoolean()) {
                    requestStop(instance);
                    return;
                }
            }
            watchdog(instance);
        });
    }

    private void lost(Instance instance) {
        SshDevJobConnector.Channel channel;
        synchronized (this) {
            if (instance.closed) return;
            instance.closed = true;
            State previous = instance.latest().state();
            if (previous == State.RUNNING) {
                if (instance.runAdmitted) {
                    instance.record(State.OUTCOME_UNKNOWN, "OUTCOME_UNKNOWN");
                    publishWatch(instance, cz.auderis.audatty.mcp.api.McpWatch.Kind.DISCONNECTED, false);
                } else {
                    instance.record(State.UNAVAILABLE, "NOT_SENT");
                }
            } else if (previous == State.OPENING) {
                instance.record(State.UNAVAILABLE, instance.stopping ? instance.stopReason : "RUNNER_UNAVAILABLE");
            } else if (previous == State.READY) {
                instance.record(State.STOPPED, "CHANNEL_CLOSED");
            }
            channel = instance.channel;
        }
        if (channel != null) {
            try {
                channel.close();
            } catch (IOException failure) {
                log.warn("Development job channel cleanup failed instanceId={}", instance.id);
            }
        }
    }

    private void publishWatch(Instance instance, cz.auderis.audatty.mcp.api.McpWatch.Kind kind, boolean evidence) {
        String session = instance.target.sessionId();
        var ref = evidence ? new cz.auderis.audatty.mcp.api.McpCommandEvidence.Ref(session, instance.operation, "") : null;
        sessions.publishWatch(session, new cz.auderis.audatty.mcp.api.McpWatch.Event(0, instance.operation, kind,
                java.time.Instant.now(), "SSH_DEV_JOB_PROTOCOL", "HIGH", ref));
    }

    private static String id() { return UUID.randomUUID().toString(); }

    private static Result unavailable(String reason) {
        return new Result("", "", State.UNAVAILABLE, reason, null);
    }

    private void expireReceipts() {
        long now = System.nanoTime();
        receipts.values().removeIf(entry -> now - entry.issuedAt() >= RETENTION_NANOS);
    }

    private void retain(Instance instance, Result result) {
        expireReceipts();
        var previous = receipts.get(result.operationId());
        long issuedAt = previous == null ? instance.issuedAt : previous.issuedAt();
        if (System.nanoTime() - issuedAt >= RETENTION_NANOS) return;
        receipts.put(result.operationId(), new Retained(result, issuedAt, instance.client, instance.target));
        while (receipts.size() > 32) receipts.pollFirstEntry();
    }

    private final class Instance {
        final String id = id();
        final AppMcpSessionRegistry.DevJobTarget target;
        final McpClientIdentity client;
        Result latest;
        String operation = id();
        long issuedAt = System.nanoTime();
        String stopOperation;
        String stopReason;
        boolean runAdmitted;
        boolean started;
        long stdoutBytes;
        long stderrBytes;
        boolean stdoutTruncated;
        boolean stderrTruncated;
        boolean countsFinal;
        java.time.Instant completedAt;
        long sequence;
        boolean stopping;
        boolean closed;
        volatile SshDevJobConnector.Channel channel;
        final StringBuilder stdout = new StringBuilder();
        final StringBuilder stderr = new StringBuilder();
        Integer exitStatus;

        Instance(AppMcpSessionRegistry.DevJobTarget target, McpClientIdentity client) {
            this.target = target;
            this.client = client;
        }

        Result latest() { return latest; }

        void record(State state, String reason) {
            latest = new Result(id, operation, state, reason, null, exitStatus, stdoutBytes, stderrBytes,
                    stdoutTruncated, stderrTruncated, countsFinal);
            retain(this, latest);
            log.info("MCP development job instanceId={} operationId={} reason={}", id, operation, reason);
        }

        void append(SshDevJobProtocol.Kind kind, String text) {
            var output = kind == SshDevJobProtocol.Kind.STDOUT ? stdout : stderr;
            String candidate = output + text;
            String bounded = EvidenceText.bound(candidate);
            boolean truncated = bounded.length() != candidate.length();
            long bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            if (kind == SshDevJobProtocol.Kind.STDOUT) {
                stdoutBytes += bytes;
                stdoutTruncated |= truncated;
            } else {
                stderrBytes += bytes;
                stderrTruncated |= truncated;
            }
            output.setLength(0);
            output.append(bounded);
            record(State.RUNNING, "STARTED");
        }

        SshDevJobProtocol.Request request(String kind, String recipe, String directory) {
            return new SshDevJobProtocol.Request(SshDevJobProtocol.VERSION, id, operation, kind, recipe, directory);
        }
    }
}
