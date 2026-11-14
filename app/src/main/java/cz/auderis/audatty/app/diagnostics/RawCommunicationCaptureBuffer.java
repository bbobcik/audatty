package cz.auderis.audatty.app.diagnostics;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stores a bounded live capture of raw incoming and outgoing terminal-session bytes.
 */
public final class RawCommunicationCaptureBuffer {

    private static final int DEFAULT_PACKET_LIMIT = 2_000;

    private final Object monitor;
    private final Clock clock;
    private final int packetLimit;
    private final ArrayDeque<RawCommunicationPacket> packets;
    private final CopyOnWriteArrayList<RawCommunicationCaptureListener> listeners;

    /**
     * Creates a capture buffer using the system clock and the default packet limit.
     */
    public RawCommunicationCaptureBuffer() {
        this(Clock.systemDefaultZone(), DEFAULT_PACKET_LIMIT);
    }

    /**
     * Creates a capture buffer with explicit time and size controls.
     */
    public RawCommunicationCaptureBuffer(Clock clock, int packetLimit) {
        if (packetLimit <= 0) {
            throw new IllegalArgumentException("Raw communication packet limit must be positive");
        }
        this.monitor = new Object();
        this.clock = Objects.requireNonNull(clock, "clock");
        this.packetLimit = packetLimit;
        this.packets = new ArrayDeque<>();
        this.listeners = new CopyOnWriteArrayList<>();
    }

    /**
     * Captures incoming bytes after terminal parsing determined whether printable text was displayed.
     */
    public void captureIncoming(byte[] bytes, boolean displayed) {
        final RawCommunicationPacketKind kind = displayed
                ? RawCommunicationPacketKind.INCOMING_DISPLAYED
                : RawCommunicationPacketKind.INCOMING_HIDDEN;
        capture(kind, bytes);
    }

    /**
     * Captures outgoing bytes with their best-known input origin.
     */
    public void captureOutgoing(RawCommunicationPacketKind kind, byte[] bytes) {
        if (!kind.outgoing()) {
            throw new IllegalArgumentException("Raw communication outgoing capture requires an outgoing packet kind");
        }
        if (kind == RawCommunicationPacketKind.OUTGOING_SENSITIVE && bytes != null && bytes.length > 0) {
            String marker = "[sensitive outgoing bytes redacted: " + bytes.length + " byte(s)]";
            capture(kind, marker.getBytes(StandardCharsets.US_ASCII));
        } else {
            capture(kind, bytes);
        }
    }

    /**
     * Registers a listener for future captured packets.
     */
    public void addListener(RawCommunicationCaptureListener listener) {
        if (listener != null) {
            listeners.add(listener);
        }
    }

    /**
     * Unregisters a previously added listener.
     */
    public void removeListener(RawCommunicationCaptureListener listener) {
        listeners.remove(listener);
    }

    /**
     * Returns a defensive snapshot of packets currently retained by the buffer.
     */
    public List<RawCommunicationPacket> snapshot() {
        synchronized (monitor) {
            return List.copyOf(packets);
        }
    }

    private void capture(RawCommunicationPacketKind kind, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return;
        }
        final Instant timestamp = Instant.now(clock);
        final RawCommunicationPacket packet = new RawCommunicationPacket(timestamp, kind, bytes);
        synchronized (monitor) {
            packets.addLast(packet);
            while (packets.size() > packetLimit) {
                packets.removeFirst();
            }
        }
        notifyListeners(packet);
    }

    private void notifyListeners(RawCommunicationPacket packet) {
        final List<RawCommunicationCaptureListener> listenerSnapshot = new ArrayList<>(listeners);
        for (RawCommunicationCaptureListener listener : listenerSnapshot) {
            listener.onRawCommunicationPacket(packet);
        }
    }
}
