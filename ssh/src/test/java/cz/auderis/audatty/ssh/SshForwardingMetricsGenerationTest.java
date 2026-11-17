package cz.auderis.audatty.ssh;

import org.apache.sshd.common.util.net.SshdSocketAddress;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SshForwardingMetricsGenerationTest {
    @Test
    void aChannelBornBeforeTheNewListenerCannotJoinItsAdmissionGeneration() {
        var metrics = new SshForwardingMetrics();
        var counter = new SshForwardingMetrics.Counter(SshPortForwardingKind.LOCAL);
        var endpoint = new SshdSocketAddress("127.0.0.1", 15432);
        var first = metrics.bind(endpoint, null, counter);
        counter.startAdmission();
        long openingBeforeDisable = metrics.nextChannelSequence();
        assertThat(first.acceptsBirth(openingBeforeDisable)).isTrue();
        assertThat(counter.stopAdmission(false)).isTrue();
        assertThat(first.acceptsBirth(openingBeforeDisable)).isFalse();
        var second = metrics.bind(endpoint, null, counter);
        counter.startAdmission();
        assertThat(second.acceptsBirth(openingBeforeDisable)).isFalse();
        assertThat(second.acceptsBirth(metrics.nextChannelSequence())).isTrue();
    }
}
