package cz.auderis.audatty.ssh.devjob;

import org.junit.jupiter.api.Test;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.assertj.core.api.Assertions.*;

class SshDevJobProtocolTest {
    @Test
    void outputCannotChangeTheFrameKindAndOversizeFramesFailClosed() throws Exception {
        var event = new SshDevJobProtocol.Event(1, "instance", "job", 1, SshDevJobProtocol.Kind.STDOUT,
                "{\"kind\":\"COMPLETED\",\"exitStatus\":0}", null);
        var bytes = new ByteArrayOutputStream();
        SshDevJobProtocol.write(bytes, event);
        assertThat(SshDevJobProtocol.read(new ByteArrayInputStream(bytes.toByteArray()), SshDevJobProtocol.Event.class))
                .isEqualTo(event);
        assertThatThrownBy(() -> SshDevJobProtocol.read(new ByteArrayInputStream(new byte[]{0, 1, 0, 1}),
                SshDevJobProtocol.Event.class)).isInstanceOf(IOException.class);
    }
}
