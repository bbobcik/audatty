package cz.auderis.audatty.app;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

class ApplicationShutdownTest {

    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "true,true"})
    void shouldConfirmOnlyForLiveSessionsAndStartCleanupOnce(boolean live, boolean confirmed) {
        Harness harness = new Harness(live, confirmed);
        harness.shutdown.request();
        harness.shutdown.request();

        boolean started = !live || confirmed;
        assertThat(harness.shutdown.acceptsSessions()).isEqualTo(!started);
        if (started) {
            assertThat(harness.events).containsExactlyElementsOf(
                    live ? List.of("confirm", "progress", "cleanup") : List.of("progress", "cleanup"));
            harness.cleanup.complete(null);
            harness.edt.remove().run();
            harness.shutdown.request();
            assertThat(harness.timers).isEmpty();
            assertThat(harness.events.getLast()).isEqualTo("dispose");
            assertThat(harness.events).containsOnlyOnce("cleanup", "dispose");
        } else {
            assertThat(harness.events).containsExactly("confirm", "confirm");
            assertThat(harness.timers).isEmpty();
        }
    }

    @Test
    void shouldRetryTheSameCleanupAndDisposeOnlyAfterItCompletes() {
        Harness harness = new Harness(true, true);
        harness.shutdown.request();
        harness.timers.remove().run();
        assertThat(harness.events.getLast()).contains("Retry");
        assertThat(harness.shutdown.acceptsSessions()).isFalse();
        harness.shutdown.request();
        harness.shutdown.request();
        assertThat(harness.events.getLast()).isEqualTo("progress");
        assertThat(harness.events).containsOnlyOnce("confirm", "cleanup");
        assertThat(harness.events).doesNotContain("dispose");

        harness.cleanup.complete(null);
        harness.edt.remove().run();
        assertThat(harness.timers).isEmpty();
        assertThat(harness.events.getLast()).isEqualTo("dispose");
    }

    @ParameterizedTest
    @CsvSource({"true", "false"})
    void shouldReportTerminalFailureWithoutDisposalOrRetry(boolean synchronous) {
        Harness harness = new Harness(false, true, synchronous);
        harness.shutdown.request();
        if (!synchronous) {
            harness.cleanup.completeExceptionally(new IllegalStateException("Cleanup failed"));
            harness.edt.remove().run();
        }
        harness.shutdown.request();
        assertThat(harness.shutdown.acceptsSessions()).isFalse();
        assertThat(harness.timers).isEmpty();
        assertThat(harness.events).containsExactly("progress", "cleanup", "failure");
    }

    private static final class Harness {
        final CompletableFuture<Void> cleanup = new CompletableFuture<>();
        final ArrayDeque<Runnable> edt = new ArrayDeque<>();
        final ArrayDeque<Runnable> timers = new ArrayDeque<>();
        final List<String> events = new ArrayList<>();
        final ApplicationShutdown shutdown;

        Harness(boolean live, boolean confirmed) {
            this(live, confirmed, false);
        }

        Harness(boolean live, boolean confirmed, boolean synchronousFailure) {
            shutdown = new ApplicationShutdown(
                    () -> live,
                    () -> {
                        events.add("confirm");
                        return confirmed;
                    },
                    () -> {
                        events.add("cleanup");
                        if (synchronousFailure) {
                            throw new IllegalStateException("Cleanup could not start");
                        }
                        return cleanup;
                    },
                    edt::add, timeout -> {
                        timers.add(timeout);
                        return () -> timers.remove(timeout);
                    }, () -> events.add("dispose"),
                    () -> events.add("progress"), events::add, _ -> events.add("failure"));
        }
    }
}
