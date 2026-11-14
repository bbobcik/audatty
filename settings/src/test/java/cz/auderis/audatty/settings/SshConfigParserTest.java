package cz.auderis.audatty.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies OpenSSH client configuration parsing for virtual server exposure.
 */
class SshConfigParserTest {

    @Test
    void shouldParseRepresentativeHostBlocks() {
        // Given
        String text = """
                Host prod bastion
                  HostName prod.example.test
                  User ops
                  Port 2201
                  IdentityFile ~/.ssh/id_ed25519
                
                Host *
                  User ignored
                """;

        // When
        var hosts = SshConfigParser.parse(text);

        // Then
        assertThat(hosts)
                .extracting(SshConfigHost::pattern)
                .containsExactly("prod", "bastion");
        assertThat(hosts).extracting(SshConfigHost::secondaryAlias).containsExactly(false, true);
        assertThat(hosts)
                .allSatisfy(host -> {
                    assertThat(host.hostName()).isEqualTo("prod.example.test");
                    assertThat(host.user()).isEqualTo("ops");
                    assertThat(host.port()).isEqualTo(2201);
                    assertThat(host.identityFile()).isEqualTo("~/.ssh/id_ed25519");
                });
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            'Host prod # comment', prod
            'Host "quoted"', "quoted"
            """)
    void shouldIgnoreCommentsOutsideQuotes(String line, String expectedPattern) {
        // When / Then
        assertThat(SshConfigParser.parse(line))
                .singleElement()
                .extracting(SshConfigHost::pattern)
                .isEqualTo(expectedPattern);
    }
}
