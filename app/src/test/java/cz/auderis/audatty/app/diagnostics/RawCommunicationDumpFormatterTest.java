package cz.auderis.audatty.app.diagnostics;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides raw communication dump formatter test behavior for diagnostics code.
 */
class RawCommunicationDumpFormatterTest {

    /**
     * Coordinates the should format packet direction timestamp hex and printable text helper behavior.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            INCOMING_DISPLAYED, IN
            INCOMING_HIDDEN, IN
            OUTGOING_KEYBOARD, OUT
            OUTGOING_MOUSE, OUT
            OUTGOING_OTHER, OUT
            """)
    void shouldFormatPacketDirectionTimestampHexAndPrintableText(RawCommunicationPacketKind kind, String expectedLabel) {
        // Given
        RawCommunicationDumpFormatter formatter = new RawCommunicationDumpFormatter(ZoneOffset.UTC);
        byte[] bytes = new byte[] {
                0x00, 0x01, 0x02, 0x4A,
                (byte) 0xFF, 0x31, (byte) 0xAC, 0x00,
                0x41, 0x42, 0x43, 0x44,
                (byte) 0xAB, (byte) 0xAC, (byte) 0xAD, (byte) 0xAE
        };
        RawCommunicationPacket packet = new RawCommunicationPacket(
                Instant.parse("2026-05-31T10:54:07.038Z"),
                kind,
                bytes);

        // When
        String dump = formatter.format(packet);

        // Then
        assertThat(dump).contains(expectedLabel + " [2026-05-31 10:54:07.038]");
        assertThat(dump).contains("00 01 02 4A  FF 31 AC 00  41 42 43 44  AB AC AD AE");
        assertThat(dump).contains("...J .1.. ABCD ....");
    }
}
