package cz.auderis.audatty.terminal.sim;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides terminal scenario recorder test behavior for terminal simulation code.
 */

class TerminalScenarioRecorderTest {

    /**
     * Coordinates the should export deterministic scenario capture helper behavior for the surrounding workflow.
     */
    @Test
    void shouldExportDeterministicScenarioCapture() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(4, 1), 10);
        screen.put('O');
        screen.put('K');
        TerminalScenarioRecorder recorder = new TerminalScenarioRecorder();
        recorder.recordServerOutput("OK".getBytes(StandardCharsets.UTF_8), "raw");
        recorder.recordResize(new TerminalSize(4, 1));

        // When
        String export = recorder.export(screen);

        // Then
        assertThat(export)
                .contains("created: 1970-01-01T00:00:00Z")
                .contains("1. type=SERVER_OUTPUT hex=4f4b detail=raw")
                .contains("2. type=RESIZE hex= detail=4x1")
                .contains("0: OK");
    }
}
