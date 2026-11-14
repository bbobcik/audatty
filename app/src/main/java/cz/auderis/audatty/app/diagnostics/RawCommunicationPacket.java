package cz.auderis.audatty.app.diagnostics;

import java.time.Instant;
import java.util.Arrays;

/**
 * Represents one raw byte chunk exchanged with a remote terminal session.
 */
public record RawCommunicationPacket(Instant timestamp, RawCommunicationPacketKind kind, byte[] bytes) {

    /**
     * Normalizes packet values and defensively copies raw bytes.
     */
    public RawCommunicationPacket {
        if (timestamp == null) {
            throw new IllegalArgumentException("Raw communication packet timestamp must be specified");
        }
        if (kind == null) {
            throw new IllegalArgumentException("Raw communication packet kind must be specified");
        }
        bytes = bytes == null ? new byte[0] : bytes.clone();
    }

    /**
     * Returns a defensive copy of the raw packet bytes.
     */
    @Override
    public byte[] bytes() {
        return bytes.clone();
    }

    /** Returns the number of captured bytes without copying them. */
    public int byteCount() {
        return bytes.length;
    }

    byte[] slice(int offset, int length) {
        return Arrays.copyOfRange(bytes, offset, offset + length);
    }
}
