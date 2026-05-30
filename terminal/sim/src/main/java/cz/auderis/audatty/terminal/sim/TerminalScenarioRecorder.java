package cz.auderis.audatty.terminal.sim;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Provides terminal scenario recorder behavior for terminal simulation code.
 */

public final class TerminalScenarioRecorder {

    private final List<TerminalScenarioEvent> events = new ArrayList<>();

    /**
     * Records the record server output observation for diagnostics and semantic state.
     */
    public void recordServerOutput(byte[] bytes, String detail) {
        events.add(new TerminalScenarioEvent(TerminalScenarioEventType.SERVER_OUTPUT, bytes, detail));
    }

    /**
     * Records the record client input observation for diagnostics and semantic state.
     */
    public void recordClientInput(byte[] bytes) {
        events.add(new TerminalScenarioEvent(TerminalScenarioEventType.CLIENT_INPUT, bytes, ""));
    }

    /**
     * Records the record resize observation for diagnostics and semantic state.
     */
    public void recordResize(TerminalSize size) {
        events.add(new TerminalScenarioEvent(
                TerminalScenarioEventType.RESIZE,
                new byte[0],
                size.columns() + "x" + size.rows()));
    }

    /**
     * Records the record note observation for diagnostics and semantic state.
     */
    public void recordNote(String note) {
        events.add(new TerminalScenarioEvent(TerminalScenarioEventType.NOTE, new byte[0], note));
    }

    /**
     * Handles the events operation.
     */
    public List<TerminalScenarioEvent> events() {
        return List.copyOf(events);
    }

    /**
     * Handles the export bytes operation.
     */
    public byte[] exportBytes(TerminalScreen screen) {
        return export(screen).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Handles the export operation.
     */
    public String export(TerminalScreen screen) {
        StringBuilder result = new StringBuilder();
        result.append(/* language=text */ """
                # Audatty terminal scenario
                created: %s
                size: %dx%d
                
                [events]
                """.formatted(Instant.EPOCH, screen.size()
                                                   .columns(), screen.size()
                                                                     .rows()));
        for (int index = 0; index < events.size(); index++) {
            TerminalScenarioEvent event = events.get(index);
            result.append(index + 1)
                  .append(". type=")
                  .append(event.type())
                  .append(" hex=")
                  .append(event.bytesAsHex())
                  .append(" detail=")
                  .append(escape(event.detail()))
                  .append('\n');
        }
        result.append(/* language=text */ """
                
                [screen]
                """);
        for (int row = 0; row < screen.size()
                                      .rows(); row++) {
            result.append(row)
                  .append(": ")
                  .append(escape(screen.lineText(row)
                                       .stripTrailing()))
                  .append('\n');
        }
        return result.toString();
    }

    /**
     * Coordinates the escape helper behavior for the surrounding workflow.
     */
    private String escape(String value) {
        return value
                .replace("\\", "\\\\")
                .replace("\r", "\\r")
                .replace("\n", "\\n")
                .replace("\t", "\\t");
    }
}
