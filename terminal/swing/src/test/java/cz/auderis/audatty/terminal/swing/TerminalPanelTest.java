package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TerminalPanelTest {

    @Test
    void shouldRenderAcceptedOutputIntoVisibleText() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));

        // When
        panel.acceptOutput("AB".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(panel.visibleText()).startsWith("AB");
    }

    @Test
    void shouldEstimateTerminalSizeFromComponentDimensions() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        panel.setSize(120, 60);

        // When
        TerminalSize size = panel.estimateTerminalSize();

        // Then
        assertThat(size.columns()).isGreaterThan(1);
        assertThat(size.rows()).isGreaterThan(1);
    }

    @Test
    void shouldNotifySizeListenersWhenComponentSizeChanges() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(4, 2), 10));
        List<TerminalSize> sizes = new ArrayList<>();
        panel.addSizeListener(sizes::add);

        // When
        panel.setSize(120, 60);
        panel.dispatchEvent(new java.awt.event.ComponentEvent(panel, java.awt.event.ComponentEvent.COMPONENT_RESIZED));

        // Then
        assertThat(sizes).isNotEmpty();
    }
}
