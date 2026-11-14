package cz.auderis.audatty.mcp.server;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class McpHttpIntakeTest {
    @Test
    void stalledHandlersLeaveOnlyAFiniteWaitingQueue() throws Exception {
        var started = new CountDownLatch(McpHttpIntake.ACTIVE_REQUESTS);
        var release = new CountDownLatch(1);
        try (var executor = McpHttpIntake.executor()) {
            try {
                for (int i = 0; i < McpHttpIntake.ACTIVE_REQUESTS; i++) {
                    executor.execute(() -> {
                        started.countDown();
                        try { release.await(5, TimeUnit.SECONDS); }
                        catch (InterruptedException exception) { Thread.currentThread().interrupt(); }
                    });
                }
                assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
                for (int i = 0; i < McpHttpIntake.QUEUED_REQUESTS; i++) {
                    executor.execute(() -> { });
                }
                assertThatThrownBy(() -> executor.execute(() -> { }))
                        .isInstanceOf(RejectedExecutionException.class);
            } finally {
                release.countDown();
            }
        }
    }
}
