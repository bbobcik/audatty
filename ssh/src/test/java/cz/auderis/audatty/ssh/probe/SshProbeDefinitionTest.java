package cz.auderis.audatty.ssh.probe;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides ssh probe definition test behavior for SSH probe code.
 */

class SshProbeDefinitionTest {

    /**
     * Coordinates the should create probe definition helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            os.identity,   OS identity,   cat /etc/os-release,  raw-summary
            system.uptime, Uptime,        uptime,               uptime-parser
            """)
    void shouldCreateProbeDefinition(String id, String name, String command, String parserId) {
        // When
        SshProbeDefinition definition = new SshProbeDefinition(
                id,
                name,
                "description",
                command,
                Duration.ofSeconds(3),
                SshProbeRiskLevel.READ_ONLY,
                parserId,
                List.of("cat"));

        // Then
        assertThat(definition.id()).isEqualTo(id);
        assertThat(definition.name()).isEqualTo(name);
        assertThat(definition.command()).isEqualTo(command);
        assertThat(definition.timeout()).isEqualTo(Duration.ofSeconds(3));
        assertThat(definition.riskLevel()).isEqualTo(SshProbeRiskLevel.READ_ONLY);
        assertThat(definition.parserId()).isEqualTo(parserId);
        assertThat(definition.requiredCommands()).containsExactly("cat");
    }

    /**
     * Coordinates the should validate required fields helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            id,      Name, command, true
            '',      Name, command, false
            id,      '',   command, false
            id,      Name, '',      false
            """)
    void shouldValidateRequiredFields(String id, String name, String command, boolean valid) {
        if (valid) {
            assertThat(new SshProbeDefinition(id, name, "", command, null, null, null, null))
                    .satisfies(definition -> {
                        assertThat(definition.timeout()).isEqualTo(Duration.ofSeconds(5));
                        assertThat(definition.riskLevel()).isEqualTo(SshProbeRiskLevel.READ_ONLY);
                        assertThat(definition.parserId()).isEqualTo("raw-summary");
                    });
        } else {
            assertThatThrownBy(() -> new SshProbeDefinition(id, name, "", command, null, null, null, null))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

}
