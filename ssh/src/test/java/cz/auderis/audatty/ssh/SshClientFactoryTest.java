package cz.auderis.audatty.ssh;

import org.apache.sshd.client.SshClient;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SshClientFactoryTest {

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
