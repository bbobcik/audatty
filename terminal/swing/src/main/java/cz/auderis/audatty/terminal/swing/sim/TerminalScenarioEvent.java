package cz.auderis.audatty.terminal.swing.sim;

import java.util.HexFormat;

public record TerminalScenarioEvent(TerminalScenarioEventType type, byte[] bytes, String detail) {

    public TerminalScenarioEvent {
        if (type == null) {
            throw new IllegalArgumentException("Scenario event type must be specified");
        }
        bytes = bytes == null ? new byte[0] : bytes.clone();
        detail = detail == null ? "" : detail;
    }

    @Override
    public byte[] bytes() {
        return bytes.clone();
    }

    public String bytesAsHex() {
        return HexFormat.of().formatHex(bytes);
    }
}
