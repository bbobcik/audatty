package cz.auderis.audatty.ssh.probe;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides ssh probe result test behavior for SSH probe code.
 */

class SshProbeResultTest {

    /**
     * Coordinates the should create completed probe result helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            0, SUCCEEDED
            1, FAILED
            """)
    void shouldCreateCompletedProbeResult(int exitCode, SshProbeStatus expectedStatus) {
        // Given
        SshProbeDefinition definition = definition();

        // When
        SshProbeResult result = SshProbeResult.completed(
                definition,
                exitCode,
                Duration.ofMillis(42),
                128,
                16,
                Map.of("key", "value"));

        // Then
        assertThat(result.probeId()).isEqualTo("os.identity");
        assertThat(result.status()).isEqualTo(expectedStatus);
        assertThat(result.duration()).isEqualTo(Duration.ofMillis(42));
        assertThat(result.exitCode()).hasValue(exitCode);
        assertThat(result.stdoutBytes()).isEqualTo(128);
        assertThat(result.stderrBytes()).isEqualTo(16);
        assertThat(result.rawOutputAvailable()).isTrue();
        assertThat(result.parsedFields()).containsEntry("key", "value");
    }

    /**
     * Coordinates the definition helper behavior for the surrounding workflow.
     */
    private static SshProbeDefinition definition() {
        return SshProbeDefinition.readOnly(
                "os.identity",
                "OS identity",
                "Read OS release",
                "cat /etc/os-release",
                java.util.List.of("cat"));
    }

    /**
     * Coordinates the should create timed out probe result helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource({ "1", "5" })
    void shouldCreateTimedOutProbeResult(long seconds) {
        // When
        SshProbeResult result = SshProbeResult.timedOut(definition(), Duration.ofSeconds(seconds));

        // Then
        assertThat(result.status()).isEqualTo(SshProbeStatus.TIMED_OUT);
        assertThat(result.duration()).isEqualTo(Duration.ofSeconds(seconds));
        assertThat(result.exitCode()).isEmpty();
        assertThat(result.rawOutputAvailable()).isFalse();
    }

}
