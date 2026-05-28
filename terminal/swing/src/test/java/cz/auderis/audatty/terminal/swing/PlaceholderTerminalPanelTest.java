package cz.auderis.audatty.terminal.swing;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PlaceholderTerminalPanelTest {

    @Test
    void shouldExposePlaceholderComponent() {
        // Given / When
        PlaceholderTerminalPanel panel = new PlaceholderTerminalPanel();

        // Then
        assertThat(panel.getComponentCount()).isEqualTo(1);
    }
}
