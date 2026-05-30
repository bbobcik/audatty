package cz.auderis.audatty.settings;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies virtual server profile projection from OpenSSH host entries.
 */
class SshConfigHostTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            '', PASSWORD
            '~/.ssh/id_ed25519', PUBLIC_KEY
            """)
    void shouldKeepSshOwnedFieldsReadOnlyWhileApplyingAudattyOverlay(
            String identityFile,
            SavedServerAuthentication expectedAuthentication
    ) {
        // Given
        SshConfigHost host = new SshConfigHost("prod", "prod.example.test", "ops", 2201, identityFile, List.of());
        VirtualServerOverlay overlay = new VirtualServerOverlay(
                "ssh-config",
                "prod",
                "Incident",
                new InheritableTerminalPreferences(
                        "JetBrains Mono",
                        16,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null,
                        null),
                true,
                McpAccessPreset.READ_ONLY,
                AntiIdleSettings.disabled(),
                SshKeepaliveSettings.disabled(),
                List.of());

        // When
        SavedServerProfile profile = host.toProfile(overlay);

        // Then
        assertThat(profile.name()).isEqualTo("prod");
        assertThat(profile.host()).isEqualTo("prod.example.test");
        assertThat(profile.port()).isEqualTo(2201);
        assertThat(profile.username()).isEqualTo("ops");
        assertThat(profile.authentication()).isEqualTo(expectedAuthentication);
        assertThat(profile.presentationTitle()).isEqualTo("Incident");
        assertThat(profile.terminalPreferences()
                          .fontFamily()).isEqualTo("JetBrains Mono");
        assertThat(profile.mcpAccessPreset()).isEqualTo(McpAccessPreset.READ_ONLY);
    }
}
