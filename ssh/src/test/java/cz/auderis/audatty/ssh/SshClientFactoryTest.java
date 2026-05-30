package cz.auderis.audatty.ssh;

import org.apache.sshd.client.SshClient;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides ssh client factory test behavior for SSH transport code.
 */

class SshClientFactoryTest {

    /**
     * Coordinates the should create stopped default ssh client without starting session helper behavior for the surrounding workflow.
     */
    @Test
    void shouldCreateStoppedDefaultSshClientWithoutStartingSession() throws Exception {
        // Given
        SshClientFactory factory = new SshClientFactory();

        // When
        try (SshClient client = factory.createClient()) {
            // Then
            assertThat(client.isStarted()).isFalse();
        }
    }
}
