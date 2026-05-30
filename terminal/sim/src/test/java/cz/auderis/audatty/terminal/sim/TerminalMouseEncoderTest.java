package cz.auderis.audatty.terminal.sim;

import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;

import javax.swing.JPanel;
import java.awt.event.MouseEvent;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides terminal mouse encoder test behavior for terminal simulation code.
 */

class TerminalMouseEncoderTest {

    /**
     * Coordinates the should encode mouse press as sgr mouse sequence helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEncodeMousePressAsSgrMouseSequence() {
        // Given
        JPanel source = new JPanel();
        source.setSize(100, 50);
        MouseEvent event = new MouseEvent(source, MouseEvent.MOUSE_PRESSED, 0, 0, 50, 25, 1, false, MouseEvent.BUTTON1);

        // When
        byte[] encoded = new TerminalMouseEncoder().encodePress(source, event, new TerminalSize(10, 5));

        // Then
        assertThat(new String(encoded, StandardCharsets.UTF_8)).isEqualTo("\u001B[<0;6;3M");
    }
}
