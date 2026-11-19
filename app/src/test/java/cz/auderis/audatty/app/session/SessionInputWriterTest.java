package cz.auderis.audatty.app.session;

import cz.auderis.audatty.ssh.SshConnectionState;
import cz.auderis.audatty.ssh.SshShellSession;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class SessionInputWriterTest {
    @Test
    void snippetLeaseRejectsAllCompetingInputAndRevokesQueuedAction() throws Exception {
        var writes = new java.util.concurrent.atomic.AtomicInteger();
        var ready = new CountDownLatch(1);
        var proceed = new CountDownLatch(1);
        var session = new SshShellSession() {
            public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            public void write(byte[] bytes) { writes.incrementAndGet(); }
            public void resize(TerminalSize size) { ready.countDown(); try { proceed.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
            public void close() {}
        };
        try (var writer = new SessionInputWriter(4, (s, e) -> {})) {
            var lease = writer.beginSnippetLease();
            assertThat(lease).isNotNull();
            assertThat(writer.writeWithDisposition(session, new byte[]{1}, () -> true, () -> {}, ignored -> {}, true)).isFalse();
            assertThat(writer.restrictToSudo()).isNull();
            writer.resize(session, new TerminalSize(80, 24));
            assertThat(ready.await(2, TimeUnit.SECONDS)).isTrue();
            var done = new java.util.concurrent.CompletableFuture<cz.auderis.audatty.app.session.CommandReceipt.WriteDisposition>();
            assertThat(writer.writeSnippet(session, new byte[]{2}, lease, "action", () -> true, done::complete)).isTrue();
            lease.invalidate();
            proceed.countDown();
            assertThat(done.get(2, TimeUnit.SECONDS)).isEqualTo(cz.auderis.audatty.app.session.CommandReceipt.WriteDisposition.NOT_SENT);
            assertThat(writes).hasValue(0);
            lease.close();
            assertThat(writer.write(session, new byte[]{3})).isTrue();
        } finally { proceed.countDown(); }
    }
    @Test
    void sudoGateRejectsOrdinaryInputButAllowsSudoResponse() throws Exception {
        var written = new java.util.concurrent.CompletableFuture<byte[]>();
        var session = new SshShellSession() {
            public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            public void write(byte[] bytes) { written.complete(bytes.clone()); }
            public void resize(TerminalSize size) {}
            public void close() {}
        };
        try (var writer = new SessionInputWriter(4, (handle, failure) -> {})) {
            var release = writer.restrictToSudo();
            assertThat(release).isNotNull();
            assertThat(writer.writeWithDisposition(session, new byte[]{1}, () -> true, () -> {}, ignored -> {}, true)).isFalse();
            assertThat(writer.writeSudo(session, new byte[]{2}, () -> true, ignored -> {})).isTrue();
            assertThat(written.get(2, TimeUnit.SECONDS)).containsExactly(2);
            release.run();
            assertThat(writer.write(session, new byte[]{3})).isTrue();
        }
    }
    @Test
    void operatorLeaseRejectsOtherWritersAndCannotBeReleasedByAnEarlierOwner() throws Exception {
        var session = new SshShellSession() {
            public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            public void write(byte[] bytes) {}
            public void resize(TerminalSize size) {}
            public void close() {}
        };
        try (var writer = new SessionInputWriter(4, (handle, failure) -> {})) {
            var release = writer.restrictToOperator();
            assertThat(release).isNotNull();
            assertThat(writer.write(session, new byte[]{42})).isFalse();
            var disposition = new java.util.concurrent.CompletableFuture<CommandReceipt.WriteDisposition>();
            assertThat(writer.writeWithDisposition(session, new byte[]{42}, () -> true, () -> {}, disposition::complete, true)).isTrue();
            assertThat(disposition.get(2, TimeUnit.SECONDS)).isEqualTo(CommandReceipt.WriteDisposition.SENT);
            release.run();
            var next = writer.restrictToOperator();
            assertThat(next).isNotNull();
            release.run();
            assertThat(writer.write(session, new byte[]{42})).isFalse();
            next.run();
            assertThat(writer.write(session, new byte[]{42})).isTrue();
        }
    }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void distinguishesSkippedInputFromAnIoFailure(boolean admitted) throws Exception {
        var result = new java.util.concurrent.CompletableFuture<cz.auderis.audatty.app.session.CommandReceipt.WriteDisposition>();
        var entered = new java.util.concurrent.atomic.AtomicBoolean();
        SshShellSession session = new SshShellSession() {
            public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            public void write(byte[] bytes) throws IOException { throw new IOException("fixture failure"); }
            public void resize(TerminalSize size) {}
            public void close() {}
        };
        try (var writer = new SessionInputWriter(4, (handle, failure) -> {})) {
            assertThat(writer.writeWithDisposition(session, new byte[] {1}, () -> admitted,
                    () -> entered.set(true), result::complete)).isTrue();
            assertThat(result.get(2, TimeUnit.SECONDS)).isEqualTo(admitted
                    ? cz.auderis.audatty.app.session.CommandReceipt.WriteDisposition.OUTCOME_UNKNOWN : cz.auderis.audatty.app.session.CommandReceipt.WriteDisposition.NOT_SENT);
            assertThat(entered.get()).isEqualTo(admitted);
        }
    }

    @Test
    void reportsRevokedQueuedWriteWithoutSendingIt() throws Exception {
        var entered = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        var current = new java.util.concurrent.atomic.AtomicBoolean(true);
        var result = new java.util.concurrent.CompletableFuture<Boolean>();
        var writes = new java.util.concurrent.atomic.AtomicInteger();
        SshShellSession session = new SshShellSession() {
            public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            public void write(byte[] bytes) throws IOException {
                writes.incrementAndGet();
                entered.countDown();
                try { releaseFirst.await(); } catch (InterruptedException e) { throw new IOException(e); }
            }
            public void resize(TerminalSize size) {}
            public void close() {}
        };
        try (var writer = new SessionInputWriter(4, (handle, failure) -> {})) {
            try {
                assertThat(writer.write(session, new byte[] {1})).isTrue();
                assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
                assertThat(writer.write(session, new byte[] {2}, current::get, result::complete)).isTrue();
                current.set(false);
            } finally {
                releaseFirst.countDown();
            }
            assertThat(result.get(2, TimeUnit.SECONDS)).isFalse();
            assertThat(writes.get()).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void transportFailureDiscardsSuffixAndDrainsInbound(boolean resizeFirst) throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch fail = new CountDownLatch(1);
        CountDownLatch signalled = new CountDownLatch(1);
        CountDownLatch drained = new CountDownLatch(1);
        var operations = new java.util.concurrent.atomic.AtomicInteger();
        var received = new java.io.ByteArrayOutputStream();
        SshShellSession session = new SshShellSession() {
            public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            private void failOperation() throws IOException {
                operations.incrementAndGet();
                entered.countDown();
                try { fail.await(); } catch (InterruptedException e) { throw new IOException(e); }
                throw new IOException("failure");
            }
            public void write(byte[] bytes) throws IOException { failOperation(); }
            public void resize(TerminalSize size) throws IOException { failOperation(); }
            public void close() {}
        };
        var attempt = new SessionConnectionAttempt((a, bytes) -> received.writeBytes(bytes), a -> {}, (a, failure) -> {
            a.finish(drained::countDown, true);
            signalled.countDown();
        });
        try {
            attempt.output.accept("retained".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            assertThat(resizeFirst ? attempt.input.resize(session, new TerminalSize(10, 2))
                                   : attempt.input.write(session, new byte[] {1})).isTrue();
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(attempt.input.write(session, new byte[] {2})).isTrue();
            fail.countDown();
            assertThat(signalled.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(attempt.input.write(session, new byte[] {3})).isFalse();
            assertThat(attempt.output.open()).isFalse();
            assertThat(drained.await(2, TimeUnit.SECONDS)).isTrue();
            attempt.input.awaitStopped();
            assertThat(received.toString(java.nio.charset.StandardCharsets.US_ASCII)).isEqualTo("retained");
            assertThat(operations.get()).isEqualTo(1);
        } finally {
            fail.countDown();
            attempt.stop();
        }
    }
    @Test
    void failedWriteStopsQueuedAndFutureWritesBeforeFailureCallbackReturns() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch fail = new CountDownLatch(1);
        CountDownLatch reported = new CountDownLatch(1);
        CountDownLatch finishCallback = new CountDownLatch(1);
        var writes = new java.util.concurrent.atomic.AtomicInteger();
        SshShellSession session = new SshShellSession() {
            public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            public void write(byte[] bytes) throws IOException {
                writes.incrementAndGet();
                entered.countDown();
                try { fail.await(); } catch (InterruptedException e) { throw new IOException(e); }
                throw new IOException("failed");
            }
            public void resize(TerminalSize size) {}
            public void close() {}
        };
        SessionInputWriter writer = new SessionInputWriter(4, (s, e) -> {
            reported.countDown();
            try { finishCallback.await(); } catch (InterruptedException e1) { Thread.currentThread().interrupt(); }
        });
        try {
            assertThat(writer.write(session, new byte[] {1})).isTrue();
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(writer.write(session, new byte[] {2})).isTrue();
            fail.countDown();
            assertThat(reported.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(writer.write(session, new byte[] {3})).isFalse();
            assertThat(writer.resize(session, new TerminalSize(10, 2))).isFalse();
            finishCallback.countDown();
            writer.awaitStopped();
            assertThat(writes.get()).isEqualTo(1);
        } finally {
            fail.countDown();
            finishCallback.countDown();
            writer.close();
        }
    }
    @Test
    void countLimitIncludesBlockedWriteAndCloseInterruptsIt() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        AtomicReference<byte[]> privateCopy = new AtomicReference<>();
        var failures = new java.util.concurrent.atomic.AtomicInteger();
        SshShellSession session = new SshShellSession() {
            public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            public void write(byte[] bytes) throws IOException {
                privateCopy.set(bytes);
                entered.countDown();
                try { new CountDownLatch(1).await(); } catch (InterruptedException e) {
                    interrupted.countDown();
                    throw new IOException("cancelled", e);
                }
            }
            public void resize(TerminalSize size) {}
            public void close() {}
        };
        SessionInputWriter writer = new SessionInputWriter(1, (s, e) -> failures.incrementAndGet());
        try {
            assertThat(writer.write(session, new byte[] {1})).isTrue();
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(writer.write(session, new byte[] {2})).isFalse();
            writer.close();
            assertThat(interrupted.await(2, TimeUnit.SECONDS)).isTrue();
            writer.awaitStopped();
            assertThat(privateCopy.get()).containsExactly((byte) 0);
            assertThat(failures.get()).isZero();
        } finally {
            writer.close();
        }
    }
    @Test
    void rejectsBytesBeyondLimitIncludingInFlightWrite() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        SshShellSession session = new SshShellSession() {
            public SshConnectionState state() { return SshConnectionState.CONNECTED; }
            public void write(byte[] bytes) throws IOException {
                entered.countDown();
                try { release.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }
            public void resize(TerminalSize size) {}
            public void close() {}
        };
        SessionInputWriter writer = new SessionInputWriter(4, (s, e) -> {});
        try {
            assertThat(writer.write(session, new byte[600_000])).isTrue();
            assertThat(entered.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(writer.write(session, new byte[500_000])).isFalse();
        } finally {
            writer.close();
            release.countDown();
            writer.awaitStopped();
        }
    }
}
