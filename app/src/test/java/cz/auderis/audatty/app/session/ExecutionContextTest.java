package cz.auderis.audatty.app.session;

import cz.auderis.audatty.terminal.core.paste.PasteInspectionResult;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicy;
import cz.auderis.audatty.terminal.swing.TerminalPastePolicyContext;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class ExecutionContextTest {
    @ParameterizedTest
    @CsvSource({
            "PRODUCTION, PASTE_IMMEDIATELY, CONFIRM_MULTILINE",
            "PRODUCTION, REJECT_MULTILINE, REJECT_MULTILINE",
            "TEST, PASTE_IMMEDIATELY, PASTE_IMMEDIATELY"
    })
    void strengthensOnlyProductionPaste(ExecutionContext.Environment environment, TerminalPastePolicy configured,
                                         TerminalPastePolicy applied) {
        var input = new TerminalPastePolicyContext(configured, new PasteInspectionResult(List.of()), 4, 1, false);
        assertThat(new ExecutionContext(environment, Optional.empty()).pasteContext(input).policy()).isEqualTo(applied);
    }
}
