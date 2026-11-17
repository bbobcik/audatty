package cz.auderis.audatty.app;

import cz.auderis.audatty.mcp.api.McpClientIdentity;
import cz.auderis.audatty.mcp.api.McpDevJob;
import cz.auderis.audatty.ssh.devjob.SshDevJobConnector.Channel;
import cz.auderis.audatty.ssh.devjob.SshDevJobProtocol.Event;
import cz.auderis.audatty.ssh.devjob.SshDevJobProtocol.Request;
import cz.auderis.audatty.ssh.devjob.SshDevJobProtocol.Kind;
import org.junit.jupiter.api.Test;

import java.io.EOFException;
import java.io.IOException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class DevJobServiceTest {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void retainsOperationAfterDisconnectOrAcknowledgedStop(boolean stop) throws Exception {
        var executionAllowed = new java.util.concurrent.atomic.AtomicBoolean(true);
        var runs = new AtomicInteger();
        var started = new java.util.concurrent.CountDownLatch(1);
        var received = new LinkedBlockingQueue<Event>();
        var channel = new Channel() {
            @Override public void send(Request request) {
                if ("HELLO".equals(request.kind())) {
                    received.add(new Event(2, request.instanceId(), request.operationId(), 1, Kind.READY, null, null));
                } else if ("RUN".equals(request.kind())) {
                    runs.incrementAndGet();
                    received.add(new Event(2, request.instanceId(), request.operationId(), 2, Kind.STARTED, null, null));
                    received.add(new Event(2, request.instanceId(), request.operationId(), 3,
                            Kind.STDOUT, "{\"kind\":\"COMPLETED\"}", null));
                    started.countDown();
                } else if (stop && "STOP".equals(request.kind())) {
                    received.add(new Event(2, request.instanceId(), request.operationId(), 4, Kind.CANCELLED, null, null, 20L, 0L, false, false, "STOPPED"));
                }
            }
            @Override public Event read() throws IOException {
                try {
                    var event = received.poll(1, TimeUnit.SECONDS);
                    if (event != null) return event;
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                }
                throw new EOFException();
            }
            @Override public void close() {}
        };
        var client = new McpClientIdentity("fixture", true, () -> true);
        var registry = new AppMcpSessionRegistry();
        var service = new DevJobService(registry, (session, identity) ->
                "fixture".equals(session) && identity == client
                        ? new AppMcpSessionRegistry.DevJobTarget(session, null, "pin", executionAllowed::get, () -> true) : null,
                (parameters, pin, permitted) -> channel);
        assertThat(service.open(new McpDevJob.OpenRequest("other", "."), client).reasonCode())
                .isEqualTo("CAPABILITY_DENIED");
        var open = service.open(new McpDevJob.OpenRequest("fixture", "."), client);
        awaitState(service, open.operationId(), client, McpDevJob.State.READY);
        var run = service.run(open.instanceId(), "fixture-test", client);
        assertThat(started.await(2, TimeUnit.SECONDS)).isTrue();
        String watch = registry.watches().start("fixture", run.operationId(), client);
        if (stop) service.stop(open.instanceId(), client);
        else executionAllowed.set(false);
        var closed = awaitState(service, run.operationId(), client,
                stop ? McpDevJob.State.STOPPED : McpDevJob.State.OUTCOME_UNKNOWN);
        if (stop) assertThat(registry.watches().read(watch, 0, client).terminalEvent()).isNotNull();
        assertThat(closed.operationId()).isEqualTo(run.operationId());
        assertThat(runs.get()).isEqualTo(1);
    }

    @Test
    void watchdogDoesNotReopenTheOperatorDialog() throws Exception {
        var client = new McpClientIdentity("fixture", true, () -> true);
        var events = new LinkedBlockingQueue<Event>();
        var duplicate = new java.util.concurrent.CountDownLatch(1);
        var first = new java.util.concurrent.CountDownLatch(1);
        var presentations = new AtomicInteger();
        var service = new DevJobService(new AppMcpSessionRegistry(),
                (session, caller) -> new AppMcpSessionRegistry.DevJobTarget(session, null, "pin", () -> true, () -> true),
                (parameters, pin, permitted) -> new Channel() {
                    @Override public void send(Request request) {
                        var kind = "HELLO".equals(request.kind()) ? Kind.READY : Kind.CANCELLED;
                        events.add(new Event(2, request.instanceId(), request.operationId(),
                                kind == Kind.READY ? 1 : 2, kind, null, null));
                    }
                    @Override public Event read() throws IOException {
                        try {
                            return events.take();
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new EOFException();
                        }
                    }
                    @Override public void close() {}
                });
        service.setOperatorOpened(id -> {
            if (presentations.incrementAndGet() == 1) first.countDown();
            else duplicate.countDown();
        });
        var opened = service.open(new McpDevJob.OpenRequest("fixture", "."), client);
        try {
            awaitState(service, opened.operationId(), client, McpDevJob.State.READY);
            assertThat(first.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(duplicate.await(1500, TimeUnit.MILLISECONDS)).isFalse();
        } finally {
            service.stop(opened.instanceId(), client);
        }
    }

    private static McpDevJob.Result awaitState(DevJobService service, String id, McpClientIdentity client,
                                              McpDevJob.State state) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        var result = service.status(id, client);
        while (result.state() != state && System.nanoTime() < deadline) {
            Thread.sleep(5);
            result = service.status(id, client);
        }
        assertThat(result.state()).isEqualTo(state);
        return result;
    }
}
