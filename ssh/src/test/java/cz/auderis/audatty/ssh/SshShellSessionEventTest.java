package cz.auderis.audatty.ssh;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides ssh shell session event test behavior for SSH transport code.
 */

class SshShellSessionEventTest {
    @Test
    void exposesDefensiveBoundedRanges() {
        SshShellSessionEvent event = SshShellSessionEvent.output(new byte[] {1, 2, 3, 4});
        byte[] range = event.copyRange(1, 2);
        assertThat(event.byteCount()).isEqualTo(4);
        assertThat(range).containsExactly((byte) 2, (byte) 3);
        range[0] = 9;
        assertThat(event.bytes()).containsExactly((byte) 1, (byte) 2, (byte) 3, (byte) 4);
    }

    /**
     * Coordinates the should defensively copy output bytes helper behavior for the surrounding workflow.
     */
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

    /**
     * Coordinates the should include exception type in failure message helper behavior for the surrounding workflow.
     */
    @Test
    void shouldIncludeExceptionTypeInFailureMessage() {
        // When
        SshShellSessionEvent event = SshShellSessionEvent.failure(new IllegalStateException("bad state"));

        // Then
        assertThat(event.message()).isEqualTo("IllegalStateException: bad state");
    }

    /**
     * Coordinates the should carry connection step attributes helper behavior for the surrounding workflow.
     */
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
