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
    @Test
    void disconnectKeepsTheOperationAndNeverReplaysIt() throws Exception {
        var runs = new AtomicInteger();
        var received = new LinkedBlockingQueue<Event>();
        var channel = new Channel() {
            @Override public void send(Request request) {
                if ("HELLO".equals(request.kind())) {
                    received.add(new Event(1, request.instanceId(), request.operationId(), 1, Kind.READY, null, null));
                } else if ("RUN".equals(request.kind())) {
                    runs.incrementAndGet();
                    received.add(new Event(1, request.instanceId(), request.operationId(), 2, Kind.STARTED, null, null));
                    received.add(new Event(1, request.instanceId(), request.operationId(), 3,
                            Kind.STDOUT, "{\"kind\":\"COMPLETED\"}", null));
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
        var service = new DevJobService(new AppMcpSessionRegistry(), (session, identity) ->
                "fixture".equals(session) && identity == client
                        ? new AppMcpSessionRegistry.DevJobTarget(session, null, "pin", () -> true) : null,
                (parameters, pin, permitted) -> channel);
        assertThat(service.open(new McpDevJob.OpenRequest("other", "."), client).reasonCode())
                .isEqualTo("CAPABILITY_DENIED");
        var open = service.open(new McpDevJob.OpenRequest("fixture", "."), client);
        awaitState(service, open.operationId(), client, McpDevJob.State.READY);
        var run = service.run(open.instanceId(), "fixture-test", client);
        var closed = awaitState(service, run.operationId(), client, McpDevJob.State.OUTCOME_UNKNOWN);
        assertThat(closed.operationId()).isEqualTo(run.operationId());
        assertThat(runs.get()).isEqualTo(1);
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
