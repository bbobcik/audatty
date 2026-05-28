package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SshShellSessionEventTest {

    @Test
    void shouldDefensivelyCopyOutputBytes() {
        // Given
        byte[] bytes = { 1, 2 };

        // When
        SshShellSessionEvent event = SshShellSessionEvent.output(bytes);
        bytes[0] = 9;

        // Then
        assertThat(event.bytes()).containsExactly(1, 2);
    }

    @Test
    void shouldIncludeExceptionTypeInFailureMessage() {
        // When
        SshShellSessionEvent event = SshShellSessionEvent.failure(new IllegalStateException("bad state"));

        // Then
        assertThat(event.message()).isEqualTo("IllegalStateException: bad state");
    }
}
