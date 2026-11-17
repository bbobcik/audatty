package cz.auderis.audatty.app.gui.session;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Provides command editor model test behavior for desktop application code.
 */

class CommandEditorModelTest {

    /**
     * Coordinates the exact cases helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @CsvSource(textBlock = """
            command,     true
            ' ',         true
            '',          false
            """)
    void shouldReportWhetherTextCanBeSent(String input, boolean expected) {
        assertThat(CommandEditorModel.canSend(input)).isEqualTo(expected);
    }

}
