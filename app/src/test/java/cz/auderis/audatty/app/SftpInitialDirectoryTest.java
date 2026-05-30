package cz.auderis.audatty.app;

import cz.auderis.audatty.app.semantic.SessionCurrentDirectory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides sftp initial directory test behavior for desktop application code.
 */

class SftpInitialDirectoryTest {

    private static final Instant OBSERVED_AT = Instant.parse("2026-05-29T12:00:00Z");

    @ParameterizedTest
    @CsvSource(textBlock = """
            /srv/app, remote.example.test, remote.example.test, false, true, /srv/app, OSC7
            /srv/app, other.example.test, remote.example.test, true, false, /srv/app, other.example.test
            '', remote.example.test, remote.example.test, false, false, '', did not report
            """)
    void shouldDeriveSftpStartDirectoryFromTerminalCurrentDirectory(
            String path,
            String host,
            String expectedHost,
            boolean hostMismatch,
            boolean expectedTrusted,
            String expectedPath,
            String expectedDetail
    ) {
        // Given
        SessionCurrentDirectory currentDirectory = new SessionCurrentDirectory(
                "file://" + host + path,
                host,
                path,
                expectedHost,
                hostMismatch,
                OBSERVED_AT);

        // When
        SftpInitialDirectory result = SftpInitialDirectory.from(currentDirectory);

        // Then
        assertThat(result.path()).isEqualTo(expectedPath);
        assertThat(result.available()).isEqualTo(!expectedPath.isBlank());
        assertThat(result.trusted()).isEqualTo(expectedTrusted);
        assertThat(result.detail()).contains(expectedDetail);
    }

    /**
     * Coordinates the should return unavailable directory when no terminal current directory exists helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReturnUnavailableDirectoryWhenNoTerminalCurrentDirectoryExists() {
        // When
        SftpInitialDirectory result = SftpInitialDirectory.from(Optional.empty());

        // Then
        assertThat(result.available()).isFalse();
        assertThat(result.trusted()).isFalse();
        assertThat(result.detail()).contains("No terminal current directory");
    }

}
