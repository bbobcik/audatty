package cz.auderis.audatty.app.diagnostics;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Provides raw communication capture buffer test behavior for diagnostics code.
 */
class RawCommunicationCaptureBufferTest {

    @org.junit.jupiter.api.Test
    void cursorContinuesInOrderAndSkipsEvictedEntries() {
        RawCommunicationCaptureBuffer buffer = new RawCommunicationCaptureBuffer(CLOCK, 2);
        buffer.captureIncoming(new byte[] {1, 2, 3}, true);
        var first = buffer.read(1, 0, 2);
        assertThat(first.packet().bytes()).containsExactly(1, 2);
        var second = buffer.read(first.nextSequence(), first.nextOffset(), 2);
        assertThat(second.packet().bytes()).containsExactly(3);
        buffer.captureIncoming(new byte[] {4}, true);
        buffer.captureIncoming(new byte[] {5}, true);
        var afterEviction = buffer.read(1, 0, 2);
        assertThat(afterEviction.packet().bytes()).containsExactly(4);
        var last = buffer.read(afterEviction.nextSequence(), afterEviction.nextOffset(), 2);
        assertThat(last.packet().bytes()).containsExactly(5);
        assertThat(buffer.read(last.nextSequence(), last.nextOffset(), 2)).isNull();
    }

    @org.junit.jupiter.api.Test
    void evictsOldestPacketsWhenRawByteLimitIsExceeded() {
        RawCommunicationCaptureBuffer buffer = new RawCommunicationCaptureBuffer(CLOCK, 10);
        buffer.captureIncoming(new byte[600_000], true);
        buffer.captureIncoming(new byte[600_000], false);
        assertThat(buffer.snapshot()).singleElement().satisfies(packet -> {
            assertThat(packet.kind()).isEqualTo(RawCommunicationPacketKind.INCOMING_HIDDEN);
            assertThat(packet.bytes()).hasSize(600_000);
        });
    }

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-05-31T10:54:07.038Z"), ZoneOffset.UTC);

    /**
     * Coordinates the should capture packet kinds helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            incoming-displayed, true, INCOMING_DISPLAYED
            incoming-hidden, false, INCOMING_HIDDEN
            """)
    void shouldCaptureIncomingPacketKinds(String ignoredScenario, boolean displayed, RawCommunicationPacketKind expectedKind) {
        // Given
        RawCommunicationCaptureBuffer buffer = new RawCommunicationCaptureBuffer(CLOCK, 4);

        // When
        buffer.captureIncoming(new byte[] { 0x41 }, displayed);

        // Then
        assertThat(buffer.snapshot()).singleElement()
                                     .satisfies(packet -> assertThat(packet.kind()).isEqualTo(expectedKind));
    }

    /**
     * Coordinates the should retain bounded defensive snapshots helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            OUTGOING_KEYBOARD
            OUTGOING_MOUSE
            OUTGOING_OTHER
            """)
    void shouldRetainBoundedDefensiveSnapshots(RawCommunicationPacketKind kind) {
        // Given
        RawCommunicationCaptureBuffer buffer = new RawCommunicationCaptureBuffer(CLOCK, 2);
        byte[] firstPacket = new byte[] { 0x01 };
        byte[] secondPacket = new byte[] { 0x02 };
        byte[] thirdPacket = new byte[] { 0x03 };

        // When
        buffer.captureOutgoing(kind, firstPacket);
        buffer.captureOutgoing(kind, secondPacket);
        buffer.captureOutgoing(kind, thirdPacket);
        firstPacket[0] = 0x7F;
        secondPacket[0] = 0x7F;
        thirdPacket[0] = 0x7F;

        // Then
        assertThat(buffer.snapshot()).hasSize(2);
        assertThat(buffer.snapshot().get(0).bytes()).containsExactly((byte) 0x02);
        assertThat(buffer.snapshot().get(1).bytes()).containsExactly((byte) 0x03);
    }

    /**
     * Coordinates the should notify listeners helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            OUTGOING_KEYBOARD, 1
            OUTGOING_MOUSE, 1
            OUTGOING_OTHER, 1
            """)
    void shouldNotifyListeners(RawCommunicationPacketKind kind, int expectedNotifications) {
        // Given
        RawCommunicationCaptureBuffer buffer = new RawCommunicationCaptureBuffer(CLOCK, 4);
        List<RawCommunicationPacket> observedPackets = new ArrayList<>();
        buffer.addListener(observedPackets::add);

        // When
        buffer.captureOutgoing(kind, new byte[] { 0x41 });

        // Then
        assertThat(observedPackets).hasSize(expectedNotifications);
    }

    /**
     * Coordinates the should reject incoming kind for outgoing capture helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            INCOMING_DISPLAYED
            INCOMING_HIDDEN
            """)
    void shouldRejectIncomingKindForOutgoingCapture(RawCommunicationPacketKind kind) {
        // Given
        RawCommunicationCaptureBuffer buffer = new RawCommunicationCaptureBuffer(CLOCK, 4);

        // When / Then
        assertThatThrownBy(() -> buffer.captureOutgoing(kind, new byte[] { 0x41 }))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("outgoing");
    }
}
