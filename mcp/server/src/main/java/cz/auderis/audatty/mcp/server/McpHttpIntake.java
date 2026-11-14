package cz.auderis.audatty.mcp.server;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Finite HTTP admission independent of protocol, identity, and application work queues. */
final class McpHttpIntake {
    static final int ACTIVE_REQUESTS = 8;
    static final int QUEUED_REQUESTS = 16;
    static final int RESPONSE_DEADLINE_SECONDS = 75;

    private McpHttpIntake() { }

    static ThreadPoolExecutor executor() {
        return new ThreadPoolExecutor(ACTIVE_REQUESTS, ACTIVE_REQUESTS, 0, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(QUEUED_REQUESTS), Thread.ofVirtual().name("mcp-http-", 0).factory(),
                new ThreadPoolExecutor.AbortPolicy());
    }
}
