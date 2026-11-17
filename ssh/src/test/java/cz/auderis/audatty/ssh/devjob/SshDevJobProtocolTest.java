package cz.auderis.audatty.ssh.devjob;

import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.assertj.core.api.Assertions.*;

class SshDevJobProtocolTest {
    @Test
    void v2TerminalFrameKeepsFinalCountsSeparateFromPreviewAndExit() throws Exception {
        var event = new SshDevJobProtocol.Event(SshDevJobProtocol.VERSION, "instance", "job", 7,
                SshDevJobProtocol.Kind.CANCELLED, null, null, 16_384L, 0L, true, false, "DEADLINE_EXCEEDED");
        var encoded = new ByteArrayOutputStream();
        SshDevJobProtocol.write(encoded, event);
        var decoded = SshDevJobProtocol.read(new ByteArrayInputStream(encoded.toByteArray()), SshDevJobProtocol.Event.class);
        assertThat(decoded).isEqualTo(event);
        assertThat(decoded.hasFinalCounts()).isTrue();
        assertThat(decoded.exitStatus()).isNull();
        assertThat(new SshDevJobProtocol.Event(2, "instance", "job", 7,
                SshDevJobProtocol.Kind.COMPLETED, null, 0).hasFinalCounts()).isFalse();
    }

    @Test
    void outputCannotChangeTheFrameKindAndOversizeFramesFailClosed() throws Exception {
        var event = new SshDevJobProtocol.Event(SshDevJobProtocol.VERSION, "instance", "job", 1, SshDevJobProtocol.Kind.STDOUT,
                "{\"kind\":\"COMPLETED\",\"exitStatus\":0}", null);
        var bytes = new ByteArrayOutputStream();
        SshDevJobProtocol.write(bytes, event);
        assertThat(SshDevJobProtocol.read(new ByteArrayInputStream(bytes.toByteArray()), SshDevJobProtocol.Event.class))
                .isEqualTo(event);
        assertThatThrownBy(() -> SshDevJobProtocol.read(new ByteArrayInputStream(new byte[]{0, 1, 0, 1}),
                SshDevJobProtocol.Event.class)).isInstanceOf(IOException.class);
    }
}
