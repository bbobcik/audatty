package cz.auderis.audatty.app;

import com.google.inject.Inject;
import com.google.inject.Singleton;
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
final class DevJobService {
    private static final Set<String> RECIPES = Set.of("fixture-prepare", "fixture-test");
    private final AppMcpSessionRegistry sessions;
    private final java.util.function.BiFunction<String, McpClientIdentity, AppMcpSessionRegistry.DevJobTarget> targets;
    private final ChannelFactory connector;

    @FunctionalInterface
    interface ChannelFactory {
        SshDevJobConnector.Channel open(cz.auderis.audatty.ssh.SshConnectionParameters parameters,
                                        String fingerprint, java.util.function.BooleanSupplier permitted) throws IOException;
    }
    private Instance active;
    private java.util.function.Consumer<String> operatorOpened = ignored -> {};

    @Inject
    DevJobService(AppMcpSessionRegistry sessions, SshClientFactory factory, HostKeyPolicy hostKeys) {
        this(sessions, sessions::devJobTarget, new SshDevJobConnector(new ApacheMinaSshConnectionSetup(factory, hostKeys))::open);
    }

    DevJobService(AppMcpSessionRegistry sessions,
                  java.util.function.BiFunction<String, McpClientIdentity, AppMcpSessionRegistry.DevJobTarget> targets,
                  ChannelFactory connector) {
        this.sessions = sessions;
        this.targets = targets;
        this.connector = connector;
    }

    synchronized Result open(OpenRequest request, McpClientIdentity client) {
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

    synchronized Result run(String instanceId, String recipeId, McpClientIdentity client) {
        var instance = permitted(instanceId, client);
        if (instance == null) return unavailable("CAPABILITY_DENIED");
        if (recipeId == null || !RECIPES.contains(recipeId)) return unavailable("RECIPE_UNAVAILABLE");
        State state = instance.latest().state();
        if (instance.closed || instance.stopping || (state != State.READY && state != State.COMPLETED)) {
            return unavailable("JOB_SESSION_BUSY");
        }
        instance.operation = id();
        instance.stdout.setLength(0);
        instance.stderr.setLength(0);
        instance.exitStatus = null;
        instance.record(State.RUNNING, "DISPATCHING");
        String sessionId = instance.target.sessionId();
        sessions.watches().register(sessionId, instance.operation,
                identity -> identity == instance.client && instance.target.permitted().getAsBoolean());
        var command = instance.request("RUN", recipeId, "");
        Thread.startVirtualThread(() -> send(instance, command));
        return instance.latest();
    }

    synchronized Result status(String operationId, McpClientIdentity client) {
        if (active == null || active.client != client || !client.allowsControl()
                || !active.target.permitted().getAsBoolean()) return unavailable("CAPABILITY_DENIED");
        return active.results.getOrDefault(operationId, unavailable("OPERATION_UNAVAILABLE"));
    }

    synchronized Result stop(String instanceId, McpClientIdentity client) {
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
        var output = McpCommandEvidenceService.bound(active.stdout + "\n[stderr]\n" + active.stderr);
        return new Preview(active.id, active.operation, output);
    }

    synchronized boolean approve(Preview preview) {
        if (active == null || !active.id.equals(preview.instanceId()) || !active.operation.equals(preview.operationId())
                || !active.target.permitted().getAsBoolean()) return false;
        var evidence = sessions.evidence();
        var instance = active;
        var ref = new cz.auderis.audatty.mcp.api.McpCommandEvidence.Ref(instance.target.sessionId(), instance.operation, "");
        evidence.register(ref, instance.client, instance.target.permitted());
        var approved = evidence.approve(ref, preview.text(), instance.client, instance.exitStatus, false,
                "SSH_DEV_JOB_PROTOCOL", "HIGH");
        approved.ifPresent(reference -> {
            var previous = instance.latest();
            instance.results.put(instance.operation, new Result(instance.id, instance.operation,
                    previous.state(), previous.reasonCode(), reference));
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
        if (instance.closed || instance.stopping) return;
        instance.stopping = true;
        var request = instance.request("STOP", "", "");
        if (instance.channel != null) Thread.startVirtualThread(() -> send(instance, request));
        CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS).execute(() -> lost(instance));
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
        if (instance.closed || !instance.target.permitted().getAsBoolean()) return false;
        if (event.version() != SshDevJobProtocol.VERSION || !instance.id.equals(event.instanceId())
                || !instance.operation.equals(event.operationId()) || event.sequence() != ++instance.sequence
                || event.kind() == null) throw new IOException("Unexpected development job event");
        State previous = instance.latest().state();
        switch (event.kind()) {
            case READY -> {
                if (previous != State.OPENING) throw new IOException("Unexpected READY event");
                instance.record(State.READY, "READY");
            }
            case STARTED -> {
                if (previous != State.RUNNING) throw new IOException("Unexpected STARTED event");
                instance.record(State.RUNNING, "STARTED");
            }
            case STDOUT, STDERR -> {
                if (previous != State.RUNNING || event.text() == null) throw new IOException("Unexpected output");
                instance.append(event.kind(), event.text());
            }
            case COMPLETED -> {
                if (previous != State.RUNNING || event.exitStatus() == null) throw new IOException("Unexpected completion");
                instance.exitStatus = event.exitStatus();
                instance.record(State.COMPLETED, event.exitStatus() == 0 ? "COMPLETED" : "COMMAND_FAILED");
                publishWatch(instance, cz.auderis.audatty.mcp.api.McpWatch.Kind.COMPLETED, true);
            }
            case BLOCKED -> {
                instance.record(State.BLOCKED, "OPERATOR_ATTENTION");
                publishWatch(instance, cz.auderis.audatty.mcp.api.McpWatch.Kind.OPERATOR_ATTENTION, false);
            }
            case CANCELLED -> {
                if (!instance.stopping) throw new IOException("Unexpected cancellation");
                instance.record(State.STOPPED, "STOPPED");
                publishWatch(instance, cz.auderis.audatty.mcp.api.McpWatch.Kind.CANCELLED, false);
                instance.closed = true;
                return false;
            }
        }
        return true;
    }

    private void send(Instance instance, SshDevJobProtocol.Request request) {
        try {
            if ("STOP".equals(request.kind()) || instance.target.permitted().getAsBoolean()) {
                instance.channel.send(request);
            } else {
                lost(instance);
            }
        } catch (IOException | RuntimeException failure) {
            lost(instance);
        }
    }

    private void watchdog(Instance instance) {
        CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS).execute(() -> {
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
            if (previous == State.RUNNING || previous == State.BLOCKED) {
                instance.record(State.OUTCOME_UNKNOWN, "OUTCOME_UNKNOWN");
                publishWatch(instance, cz.auderis.audatty.mcp.api.McpWatch.Kind.DISCONNECTED, false);
            } else if (previous != State.COMPLETED) {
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
        sessions.watches().publish(session, new cz.auderis.audatty.mcp.api.McpWatch.Event(0, instance.operation, kind,
                java.time.Instant.now(), "SSH_DEV_JOB_PROTOCOL", "HIGH", ref));
    }

    private static String id() { return UUID.randomUUID().toString(); }

    private static Result unavailable(String reason) {
        return new Result("", "", State.UNAVAILABLE, reason, null);
    }

    private static final class Instance {
        final String id = id();
        final AppMcpSessionRegistry.DevJobTarget target;
        final McpClientIdentity client;
        final LinkedHashMap<String, Result> results = new LinkedHashMap<>();
        String operation = id();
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

        Result latest() { return results.get(operation); }

        void record(State state, String reason) {
            results.put(operation, new Result(id, operation, state, reason, null));
            while (results.size() > 32) results.pollFirstEntry();
            log.info("MCP development job instanceId={} operationId={} reason={}", id, operation, reason);
        }

        void append(SshDevJobProtocol.Kind kind, String text) {
            var output = kind == SshDevJobProtocol.Kind.STDOUT ? stdout : stderr;
            if (output.length() < 8192) {
                String bounded = McpCommandEvidenceService.bound(output + text);
                output.setLength(0);
                output.append(bounded);
            }
        }

        SshDevJobProtocol.Request request(String kind, String recipe, String directory) {
            return new SshDevJobProtocol.Request(SshDevJobProtocol.VERSION, id, operation, kind, recipe, directory);
        }
    }
}
