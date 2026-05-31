package cz.auderis.audatty.app.diagnostics;

/**
 * Receives raw communication packets as they are captured for a terminal session.
 */
@FunctionalInterface
public interface RawCommunicationCaptureListener {

    /**
     * Handles a newly captured packet.
     */
    void onRawCommunicationPacket(RawCommunicationPacket packet);
}
