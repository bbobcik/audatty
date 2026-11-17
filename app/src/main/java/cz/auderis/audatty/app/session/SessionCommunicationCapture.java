package cz.auderis.audatty.app.session;

import cz.auderis.audatty.app.diagnostics.RawCommunicationCaptureBuffer;
import cz.auderis.audatty.app.diagnostics.RawCommunicationPacketKind;

import java.util.function.BooleanSupplier;

/** Collects diagnostics for the explicitly selected, non-sensitive connection attempt. */
final class SessionCommunicationCapture {
    private final RawCommunicationCaptureBuffer buffer = new RawCommunicationCaptureBuffer();
    private SessionConnectionAttempt recording;
    private SessionConnectionAttempt sensitive;

    RawCommunicationCaptureBuffer buffer() {
        return buffer;
    }

    boolean begin(SessionConnectionAttempt attempt, BooleanSupplier permitted) {
        if (attempt == null || attempt == sensitive || !permitted.getAsBoolean()) {
            return false;
        }
        buffer.clear();
        recording = attempt;
        return true;
    }

    void end() {
        recording = null;
        buffer.clear();
    }

    void reset() {
        end();
        sensitive = null;
    }

    boolean active() {
        return recording != null;
    }

    void markSensitive(SessionConnectionAttempt attempt) {
        sensitive = attempt;
    }

    void incoming(SessionConnectionAttempt attempt, byte[] bytes, boolean displayed) {
        if (attempt == recording) {
            buffer.captureIncoming(bytes, displayed);
        }
    }

    void outgoing(SessionConnectionAttempt attempt, RawCommunicationPacketKind kind, byte[] bytes) {
        if (attempt == recording && kind != RawCommunicationPacketKind.OUTGOING_SENSITIVE) {
            buffer.captureOutgoing(kind, bytes);
        }
    }
}
