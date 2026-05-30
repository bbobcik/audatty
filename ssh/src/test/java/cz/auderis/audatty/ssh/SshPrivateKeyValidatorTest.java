package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides ssh private key validator test behavior for SSH transport code.
 */

class SshPrivateKeyValidatorTest {

    private final SshPrivateKeyValidator validator = new SshPrivateKeyValidator();
    @TempDir
    Path tempDir;

    /**
     * Coordinates the should load open ssh private key file helper behavior for the surrounding workflow.
     */
    @Test
    void shouldLoadOpenSshPrivateKeyFile() throws Exception {
        // Given
        Path key = copyResourceKey("ssh/id_rsa_test");

        // When
        SshPrivateKeyValidationResult result = validator.validate(key);

        // Then
        assertThat(result.valid()).isTrue();
        assertThat(result.message()).contains("Loaded 1 private key identity");
        assertThat(validator.loadKeyPairs(key)).hasSize(1);
    }

    /**
     * Coordinates the copy resource key helper behavior for the surrounding workflow.
     */
    private Path copyResourceKey(String resourceName) throws IOException {
        Path key = tempDir.resolve("id_rsa_test");
        try (
                InputStream input = getClass().getClassLoader()
                                              .getResourceAsStream(resourceName)
        ) {
            if (input == null) {
                throw new IOException("Missing test resource: " + resourceName);
            }
            Files.copy(input, key);
        }
        return key;
    }

    /**
     * Coordinates the should reject missing private key file helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRejectMissingPrivateKeyFile() {
        // When
        SshPrivateKeyValidationResult result = validator.validate(tempDir.resolve("missing-key.txt"));

        // Then
        assertThat(result.valid()).isFalse();
        assertThat(result.message()).contains("does not exist");
    }

    /**
     * Coordinates the should reject putty private key file with clear diagnostic helper behavior for the surrounding workflow.
     */
    @Test
    void shouldRejectPuttyPrivateKeyFileWithClearDiagnostic() throws Exception {
        // Given
        Path key = tempDir.resolve("key.ppk");
        Files.write(key, new byte[] { 0x50, 0x75, 0x54, 0x54, 0x59, 0x2d, 0x55, 0x73, 0x65, 0x72, 0x2d, 0x4b, 0x65, 0x79 });

        // When
        SshPrivateKeyValidationResult result = validator.validate(key);

        // Then
        assertThat(result.valid()).isFalse();
        assertThat(result.message()).contains("Unable to read private key");
    }
}
