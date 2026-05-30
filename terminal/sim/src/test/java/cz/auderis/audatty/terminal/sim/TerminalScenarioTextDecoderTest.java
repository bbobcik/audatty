package cz.auderis.audatty.terminal.sim;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides terminal scenario text decoder test behavior for terminal simulation code.
 */

class TerminalScenarioTextDecoderTest {

    private final TerminalScenarioTextDecoder decoder = new TerminalScenarioTextDecoder();

    @ParameterizedTest
    @CsvSource(textBlock = """
            '\\e[31m', 1b5b33316d
            '\\r\\n', 0d0a
            '\\x1B[A', 1b5b41
            'ž', c5be
            """)
    void shouldDecodeEscapedScenarioText(String text, String expectedHex) {
        assertThat(HexFormat.of()
                            .formatHex(decoder.decode(text)))
                .isEqualTo(expectedHex);
    }
}
