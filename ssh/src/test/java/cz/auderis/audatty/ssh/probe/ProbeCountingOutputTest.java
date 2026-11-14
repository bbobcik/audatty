package cz.auderis.audatty.ssh.probe;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProbeCountingOutputTest {

    @Test
    void shouldSaturateByteCountWithoutBufferingOutput() {
        var stream = new ApacheMinaSshProbeExecutor.CountingOutput();
        byte[] block = new byte[1024 * 1024];
        for (int index = 0; index < 2049; index++) {
            stream.write(block, 0, block.length);
        }
        stream.write(1);
        assertThat(stream.size()).isEqualTo(Integer.MAX_VALUE);
    }
}
