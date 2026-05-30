package cz.auderis.audatty.app;

import com.google.inject.Guice;
import com.google.inject.Injector;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides audatty module test behavior for desktop application code.
 */

class AudattyModuleTest {

    /**
     * Coordinates the should share single terminal panel instance across application helper behavior for the surrounding workflow.
     */
    @Test
    void shouldShareSingleTerminalPanelInstanceAcrossApplication() {
        // Given
        Injector injector = Guice.createInjector(new AudattyModule());

        // When
        TerminalPanel first = injector.getInstance(TerminalPanel.class);
        TerminalPanel second = injector.getInstance(TerminalPanel.class);

        // Then
        assertThat(second).isSameAs(first);
    }
}
