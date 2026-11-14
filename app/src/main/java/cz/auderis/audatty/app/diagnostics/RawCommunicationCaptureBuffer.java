package cz.auderis.audatty.app.diagnostics;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stores a bounded live capture of raw incoming and outgoing terminal-session bytes.
 */
public final class RawCommunicationCaptureBuffer {

    private static final int DEFAULT_PACKET_LIMIT = 2_000;
    private static final int MAX_BYTES = 1_048_576;

    private final Object monitor;
    private final Clock clock;
    private final int packetLimit;
    private record Entry(long sequence, RawCommunicationPacket packet) {}

    /** A bounded slice and the position to read next. */
    public record Slice(RawCommunicationPacket packet, long nextSequence, int nextOffset) {}

    private final ArrayDeque<Entry> packets;
    private final CopyOnWriteArrayList<RawCommunicationCaptureListener> listeners;
    private int retainedBytes;
    private int highWaterBytes;
    private long nextSequence = 1;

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
            return packets.stream().map(Entry::packet).toList();
        }
    }

    public void clear() {
        synchronized (monitor) {
            packets.clear();
            retainedBytes = 0;
        }
    }

    /** Returns a small slice from retained capture, skipping entries already evicted. */
    public Slice read(long sequence, int offset, int limit) {
        synchronized (monitor) {
            for (Entry entry : packets) {
                if (entry.sequence() < sequence) {
                    continue;
                }
                RawCommunicationPacket packet = entry.packet();
                int start = entry.sequence() == sequence ? offset : 0;
                int length = Math.min(limit, packet.byteCount() - start);
                RawCommunicationPacket part = new RawCommunicationPacket(packet.timestamp(), packet.kind(), packet.slice(start, length));
                boolean end = start + length == packet.byteCount();
                return new Slice(part, end ? entry.sequence() + 1 : entry.sequence(), end ? 0 : start + length);
            }
            return null;
        }
    }

    /** Returns a cursor positioned after the currently retained capture. */
    public long endSequence() {
        synchronized (monitor) {
            return nextSequence;
        }
    }

    /** Highest retained raw payload size since this buffer was created. */
    public int highWaterBytes() {
        synchronized (monitor) {
            return highWaterBytes;
        }
    }

    private void capture(RawCommunicationPacketKind kind, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return;
        }
        final Instant timestamp = Instant.now(clock);
        final int length = Math.min(bytes.length, MAX_BYTES);
        final RawCommunicationPacket packet;
        synchronized (monitor) {
            while (!packets.isEmpty() && (packets.size() >= packetLimit || retainedBytes > MAX_BYTES - length)) {
                retainedBytes -= packets.removeFirst().packet().byteCount();
            }
            final byte[] retained = bytes.length > MAX_BYTES
                    ? Arrays.copyOfRange(bytes, bytes.length - MAX_BYTES, bytes.length) : bytes;
            packet = new RawCommunicationPacket(timestamp, kind, retained);
            packets.addLast(new Entry(nextSequence++, packet));
            retainedBytes += packet.byteCount();
            highWaterBytes = Math.max(highWaterBytes, retainedBytes);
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
