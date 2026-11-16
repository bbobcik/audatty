package cz.auderis.audatty.app;

import cz.auderis.audatty.terminal.core.TerminalCapture;
import cz.auderis.audatty.terminal.core.TerminalCell;
import cz.auderis.audatty.terminal.core.TerminalTextStyle;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TerminalCaptureOutputTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void keepsPlainAndRichCaptureOutputPortable(boolean preserveSpaces) {
        var bold = TerminalTextStyle.defaults().withBold(true);
        var blank = new TerminalCell(' ');
        var capture = new TerminalCapture(List.of(
                new TerminalCapture.Row(List.of(new TerminalCell('a'), new TerminalCell('<', bold),
                        new TerminalCell('&', bold), new TerminalCell('>', bold), blank), false),
                new TerminalCapture.Row(List.of(new TerminalCell('č'), blank, blank, blank, blank), false)));

        assertThat(capture.plainText(false, preserveSpaces).getBytes(StandardCharsets.UTF_8))
                .containsExactly(("a<&>" + (preserveSpaces ? " " : "") + System.lineSeparator()
                        + "č" + (preserveSpaces ? "    " : "")).getBytes(StandardCharsets.UTF_8));
        assertThat(TerminalCaptureDialog.html(capture, false, preserveSpaces).getBytes(StandardCharsets.UTF_8))
                .containsExactly(("<!doctype html><meta charset=\"utf-8\"><pre>a<b>&lt;</b><b>&amp;</b><b>&gt;</b>"
                        + (preserveSpaces ? " " : "") + "\nč" + (preserveSpaces ? "    " : "") + "</pre>")
                        .getBytes(StandardCharsets.UTF_8));
    }
}
