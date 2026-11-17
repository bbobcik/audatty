package cz.auderis.audatty.app.session;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SessionOutputQueueTest {
    @Test
    void copiesOnlyAdmittedBoundedRangesWhileProducerIsBlocked() throws Exception {
        SessionOutputQueue queue = new SessionOutputQueue(bytes -> {}, () -> {});
        var copied = new java.util.concurrent.atomic.AtomicInteger();
        var maximum = new java.util.concurrent.atomic.AtomicInteger();
        Thread producer = Thread.ofVirtual().start(() -> queue.accept(2_000_000, (offset, length) -> {
            copied.addAndGet(length);
            maximum.accumulateAndGet(length, Math::max);
            return new byte[length];
        }, false));
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (queue.highWaterBytes() < 1_048_576 && System.nanoTime() < deadline) Thread.onSpinWait();
            assertThat(queue.highWaterBytes()).isEqualTo(1_048_576);
            assertThat(copied.get()).isEqualTo(1_048_576);
            assertThat(maximum.get()).isEqualTo(8_192);
        } finally {
            queue.close();
            producer.join();
        }
    }
    @Test
    void synchronousStartupFailsWithoutWaitingForBlockedAsyncProducer() throws Exception {
        SessionOutputQueue queue = new SessionOutputQueue(bytes -> {}, () -> {});
        CountDownLatch started = new CountDownLatch(1);
        Thread reader = Thread.ofVirtual().start(() -> {
            started.countDown();
            queue.accept(new byte[1_048_577]);
        });
        var outcome = new java.util.concurrent.CompletableFuture<Throwable>();
        try {
            assertThat(started.await(2, TimeUnit.SECONDS)).isTrue();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (queue.highWaterBytes() < 1_048_576 && System.nanoTime() < deadline) Thread.onSpinWait();
            assertThat(queue.highWaterBytes()).isEqualTo(1_048_576);
            Thread.ofVirtual().start(() -> {
                try { queue.accept(new byte[] {1}, true); outcome.complete(null); }
                catch (Throwable failure) { outcome.complete(failure); }
            });
            assertThat(outcome.get(2, TimeUnit.SECONDS)).isInstanceOf(IllegalStateException.class);
        } finally {
            queue.close();
            reader.join();
        }
    }
    @Test
    void deliversAnOversizedEventInOrderWithoutDeadlock() throws Exception {
        ByteArrayOutputStream received = new ByteArrayOutputStream();
        CountDownLatch done = new CountDownLatch(1);
        SessionOutputQueue queue = new SessionOutputQueue(received::writeBytes, () -> {});
        byte[] input = new byte[1_100_000];
        for (int i = 0; i < input.length; i++) input[i] = (byte) (i % 251);
        queue.open();
        Thread producer = Thread.ofVirtual().start(() -> { queue.accept(input); queue.finish(done::countDown); });
        try {
            assertThat(done.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(received.toByteArray()).isEqualTo(input);
        } finally {
            queue.close();
            producer.join();
        }
    }
    @Test
    void synchronousStartupCannotWaitForItsOwnPublication() {
        SessionOutputQueue queue = new SessionOutputQueue(bytes -> {}, () -> {});
        try {
            assertThatThrownBy(() -> queue.accept(new byte[1_048_577], true))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            queue.close();
        }
    }
    @Test
    void blocksAtByteLimitAndCancellationReleasesProducer() throws Exception {
        SessionOutputQueue queue = new SessionOutputQueue(bytes -> {}, () -> {});
        CountDownLatch finished = new CountDownLatch(1);
        queue.accept(new byte[600_000]);
        Thread producer = Thread.ofVirtual().start(() -> {
            queue.accept(new byte[600_000]);
            finished.countDown();
        });
        try {
            assertThat(finished.await(200, TimeUnit.MILLISECONDS)).isFalse();
            queue.close();
            assertThat(finished.await(2, TimeUnit.SECONDS)).isTrue();
        } finally {
            queue.close();
            producer.join();
        }
    }
}
