package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static java.nio.charset.StandardCharsets.US_ASCII;
import static org.assertj.core.api.Assertions.assertThat;

class SshSudoCompanionTest {
    @Test
    void placesTheTransientHelperUnderTheAccountPrivateHomeDirectory() {
        var activation = new SshSudoCompanion.Activation(java.util.UUID.fromString("ab304cac-28cb-4013-93ac-66498218076c"));
        assertThat(activation.askpassPath()).isEqualTo(".audatty-sudo/ab304cac-28cb-4013-93ac-66498218076c/askpass");
    }

    @Test
    void requestFromOneConnectionCannotAuthorizeAnotherEvenWithSameWireId() throws Exception {
        var wireA = new ByteArrayOutputStream();
        var wireB = new ByteArrayOutputStream();
        try (var a = companion(wireA, System::nanoTime); var b = companion(wireB, System::nanoTime)) {
            var first = a.nextRequest();
            var second = b.nextRequest();
            assertThat(a.approve(second, "synthetic".toCharArray())).isFalse();
            assertThat(wireA.size()).isZero();
            assertThat(a.approve(first, "synthetic".toCharArray())).isTrue();
            assertThat(a.approve(first, "duplicate".toCharArray())).isFalse();
            assertThat(wireA.toString(US_ASCII)).isEqualTo("VALUE 1 c3ludGhldGlj\n");
            assertThat(wireB.size()).isZero();
            assertThat(b.cancel(second)).isTrue();
            assertThat(wireB.toString(US_ASCII)).isEqualTo("DENY 1\n");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void refusesExpiredOrClosedRequests(boolean close) throws Exception {
        var clock = new AtomicLong();
        var wire = new ByteArrayOutputStream();
        try (var companion = companion(wire, clock::get)) {
            var request = companion.nextRequest();
            if (close) companion.close();
            else clock.set(Duration.ofSeconds(60).toNanos());
            assertThat(companion.approve(request, "synthetic".toCharArray())).isFalse();
            assertThat(wire.size()).isZero();
        }
    }

    private static SshSudoCompanion companion(ByteArrayOutputStream wire, java.util.function.LongSupplier clock) {
        return new SshSudoCompanion(new ByteArrayInputStream("ASK 1\n".getBytes(US_ASCII)), wire, () -> {}, clock);
    }
}
