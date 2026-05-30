package cz.auderis.audatty.app;

import cz.auderis.audatty.settings.PortForwardingKind;
import cz.auderis.audatty.settings.PortForwardingRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides port forwarding rule line codec test behavior for desktop application code.
 */

class PortForwardingRuleLineCodecTest {

    @ParameterizedTest
    @CsvSource(textBlock = """
            'LOCAL ENABLED web 127.0.0.1 8080 target.example.test 80', LOCAL, true, web, target.example.test, 80
            'REMOTE DISABLED db 0.0.0.0 15432 database.example.test 5432', REMOTE, false, db, database.example.test, 5432
            'DYNAMIC ENABLED socks 127.0.0.1 1080', DYNAMIC, true, socks, '', 0
            'LOCAL legacy 127.0.0.1 8080 target.example.test 80', LOCAL, true, legacy, target.example.test, 80
            """)
    void shouldParseForwardingRuleLines(
            String line,
            PortForwardingKind expectedKind,
            boolean expectedEnabled,
            String expectedName,
            String expectedTargetHost,
            int expectedTargetPort
    ) {
        List<PortForwardingRule> rules = PortForwardingRuleLineCodec.parse(line);

        assertThat(rules)
                .singleElement()
                .satisfies(rule -> {
                    assertThat(rule.kind()).isEqualTo(expectedKind);
                    assertThat(rule.enabled()).isEqualTo(expectedEnabled);
                    assertThat(rule.name()).isEqualTo(expectedName);
                    assertThat(rule.targetHost()).isEqualTo(expectedTargetHost);
                    assertThat(rule.targetPort()).isEqualTo(expectedTargetPort);
                });
    }

    /**
     * Coordinates the should format forwarding rule lines helper behavior for the surrounding workflow.
     */
    @Test
    void shouldFormatForwardingRuleLines() {
        String formatted = PortForwardingRuleLineCodec.format(List.of(
                new PortForwardingRule("id-1", "web", PortForwardingKind.LOCAL, true, "127.0.0.1", 8080, "target", 80),
                new PortForwardingRule("id-2", "socks", PortForwardingKind.DYNAMIC, false, "127.0.0.1", 1080, "", 0)));

        assertThat(formatted).isEqualTo(String.join(
                System.lineSeparator(),
                "LOCAL ENABLED web 127.0.0.1 8080 target 80",
                "DYNAMIC DISABLED socks 127.0.0.1 1080"));
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            'LOCAL broken 127.0.0.1', 6 fields
            'DYNAMIC socks 127.0.0.1 target', non-numeric port
            """)
    void shouldRejectInvalidForwardingRuleLines(String line, String expectedMessage) {
        assertThatThrownBy(() -> PortForwardingRuleLineCodec.parse(line))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(expectedMessage);
    }

}
