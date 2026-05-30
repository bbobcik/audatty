package cz.auderis.audatty.ssh.hostkey;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides file known hosts store test behavior for host-key verification code.
 */

class FileKnownHostsStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldIgnoreBlankCommentsAndMalformedLines() throws Exception {
        // Given
        Path file = tempDir.resolve("known_hosts");
        java.nio.file.Files.writeString(file, "\n# comment\nbad\n");
        FileKnownHostsStore store = new FileKnownHostsStore(file);

        // When / Then
        assertThat(store.find("example.test", 22)).isEmpty();
    }
}
