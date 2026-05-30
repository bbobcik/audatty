package cz.auderis.audatty.ssh;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides ssh terminal identity test behavior for SSH transport code.
 */

class SshTerminalIdentityTest {

    /**
     * Coordinates the should normalize terminal identity helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            xterm-256color, 0
            vt100,          1
            """)
    void shouldNormalizeTerminalIdentity(String term, int environmentEntries) {
        // Given
        Map<String, String> environment = environmentEntries == 0
                ? null
                : Map.of("COLORTERM", "truecolor");

        // When
        SshTerminalIdentity identity = new SshTerminalIdentity(term, environment);

        // Then
        assertThat(identity.term()).isEqualTo(term);
        assertThat(identity.environment()).hasSize(environmentEntries);
    }

    @ParameterizedTest
    @CsvSource({ "' '", "''" })
    void shouldRejectBlankTerm(String term) {
        assertThatThrownBy(() -> new SshTerminalIdentity(term, Map.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("SSH terminal TERM must be specified");
    }

}
