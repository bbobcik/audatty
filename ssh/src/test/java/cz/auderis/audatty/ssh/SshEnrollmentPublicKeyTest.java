package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SshEnrollmentPublicKeyTest {
    @TempDir Path home;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void acceptsOnlyAStandaloneOpenSshPublicKey(boolean valid) throws Exception {
        byte[] type = "ssh-ed25519".getBytes(StandardCharsets.US_ASCII);
        byte[] raw = HexFormat.of().parseHex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a");
        var format = ByteBuffer.allocate(8 + type.length + raw.length).putInt(type.length).put(type).putInt(raw.length).put(raw);
        String key = "ssh-ed25519 " + Base64.getEncoder().encodeToString(format.array());
        Path selected = Files.writeString(home.resolve("fixture.pub"), valid
                ? key + " ignored-comment ' $(fixture)\n"
                : "command=\"restricted\" " + key + "\n");
        if (valid) assertThat(SshEnrollmentKey.readPublicLine(selected)).isEqualTo(key);
        else assertThatThrownBy(() -> SshEnrollmentKey.readPublicLine(selected)).isInstanceOf(IOException.class);
    }
}
