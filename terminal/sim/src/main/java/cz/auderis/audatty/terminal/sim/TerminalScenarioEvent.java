package cz.auderis.audatty.terminal.sim;

import java.util.HexFormat;

/**
 * Carries terminal scenario event data across terminal simulation boundaries.
 */

public record TerminalScenarioEvent(TerminalScenarioEventType type, byte[] bytes, String detail) {

    public TerminalScenarioEvent {
        if (type == null) {
            throw new IllegalArgumentException("Scenario event type must be specified");
        }
        bytes = bytes == null ? new byte[0] : bytes.clone();
        detail = detail == null ? "" : detail;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public byte[] bytes() {
        return bytes.clone();
    }

    /**
     * Handles the bytes as hex operation.
     */
    public String bytesAsHex() {
        return HexFormat.of()
                        .formatHex(bytes);
    }
}
