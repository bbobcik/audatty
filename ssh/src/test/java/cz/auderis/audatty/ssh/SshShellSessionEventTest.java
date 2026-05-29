package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

    @ParameterizedTest
    @CsvSource(textBlock = """
            TRANSPORT_CONNECTED, SUCCEEDED, ''
            CONNECT,             FAILED,    IOException
            """)
    void shouldCarryConnectionStepAttributes(String step, String status, String detail) {
        // When
        SshShellSessionEvent event = SshShellSessionEvent.connectionStep(step, status, detail);

        // Then
        assertThat(event.type()).isEqualTo(SshShellSessionEventType.CONNECTION_STEP);
        assertThat(event.message()).isEqualTo(step);
        assertThat(event.attributes())
                .containsEntry("step", step)
                .containsEntry("status", status)
                .containsEntry("detail", detail);
    }
}
