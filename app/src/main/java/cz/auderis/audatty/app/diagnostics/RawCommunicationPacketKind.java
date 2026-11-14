package cz.auderis.audatty.app.diagnostics;

/**
 * Classifies raw communication packets for diagnostics rendering.
 */
public enum RawCommunicationPacketKind {
    INCOMING_DISPLAYED("IN"),
    INCOMING_HIDDEN("IN"),
    OUTGOING_KEYBOARD("OUT"),
    OUTGOING_MOUSE("OUT"),
    OUTGOING_OTHER("OUT"),
    OUTGOING_SENSITIVE("OUT");

    private final String label;

    RawCommunicationPacketKind(String label) {
        this.label = label;
    }

    /**
     * Returns the compact direction label shown in packet dumps.
     */
    public String label() {
        return label;
    }

    /**
     * Returns whether this kind represents bytes sent to the remote system.
     */
    public boolean outgoing() {
        return switch (this) {
            case OUTGOING_KEYBOARD, OUTGOING_MOUSE, OUTGOING_OTHER, OUTGOING_SENSITIVE -> true;
            case INCOMING_DISPLAYED, INCOMING_HIDDEN -> false;
        };
    }
}
