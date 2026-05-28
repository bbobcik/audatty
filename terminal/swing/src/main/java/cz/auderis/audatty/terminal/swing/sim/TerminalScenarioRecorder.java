package cz.auderis.audatty.terminal.swing.sim;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public final class TerminalScenarioRecorder {

    private final List<TerminalScenarioEvent> events = new ArrayList<>();

    public void recordServerOutput(byte[] bytes, String detail) {
        events.add(new TerminalScenarioEvent(TerminalScenarioEventType.SERVER_OUTPUT, bytes, detail));
    }

    public void recordClientInput(byte[] bytes) {
        events.add(new TerminalScenarioEvent(TerminalScenarioEventType.CLIENT_INPUT, bytes, ""));
    }

    public void recordResize(TerminalSize size) {
        events.add(new TerminalScenarioEvent(
                TerminalScenarioEventType.RESIZE,
                new byte[0],
                size.columns() + "x" + size.rows()));
    }

    public void recordNote(String note) {
        events.add(new TerminalScenarioEvent(TerminalScenarioEventType.NOTE, new byte[0], note));
    }

    public List<TerminalScenarioEvent> events() {
        return List.copyOf(events);
    }

    public String export(TerminalScreen screen) {
        StringBuilder result = new StringBuilder();
        result.append("# Audatty terminal scenario").append('\n');
        result.append("created: ").append(Instant.EPOCH).append('\n');
        result.append("size: ").append(screen.size().columns()).append('x').append(screen.size().rows()).append('\n');
        result.append('\n');
        result.append("[events]").append('\n');
        for (int index = 0; index < events.size(); index++) {
            TerminalScenarioEvent event = events.get(index);
            result.append(index + 1)
                    .append(". type=").append(event.type())
                    .append(" hex=").append(event.bytesAsHex())
                    .append(" detail=").append(escape(event.detail()))
                    .append('\n');
        }
        result.append('\n');
        result.append("[screen]").append('\n');
        for (int row = 0; row < screen.size().rows(); row++) {
            result.append(row)
                    .append(": ")
                    .append(escape(screen.lineText(row).stripTrailing()))
                    .append('\n');
        }
        return result.toString();
    }

    private String escape(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("\r", "\\r")
                .replace("\n", "\\n")
                .replace("\t", "\\t");
    }

    public byte[] exportBytes(TerminalScreen screen) {
        return export(screen).getBytes(StandardCharsets.UTF_8);
    }
}
