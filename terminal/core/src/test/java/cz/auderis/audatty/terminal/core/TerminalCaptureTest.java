package cz.auderis.audatty.terminal.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class TerminalCaptureTest {
    @Test
    void keepsCompleteRowsAfterLiveEditsAndHistoryEviction() throws java.io.IOException {
        var screen = new TerminalScreen(new TerminalSize(120, 2), 1_000);
        var parser = new TerminalParser(screen);
        String text = "first漢\r\n" + "middle\r\n".repeat(999) + "before\r\nlast";
        parser.accept(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var capture = TerminalCapture.snapshotRows(screen, screen.firstCapturableLine(), screen.scrolledLineCount() + 1)
                .orElseThrow();
        assertThat(TerminalCapture.sample(screen, new TerminalCapture.Point(screen.firstCapturableLine(), 0),
                new TerminalCapture.Point(screen.scrolledLineCount() + 1, 119), false)).isEmpty();

        parser.accept(("\rchanged\r\n" + "overwrite\r\n".repeat(1_002)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var exported = new java.io.StringWriter();
        capture.writePlainText(exported, false, false);

        assertThat(capture.rows()).hasSize(1_002);
        assertThat(exported.toString().lines()).hasSize(1_002);
        assertThat(exported.toString()).startsWith("first漢").endsWith("before" + System.lineSeparator() + "last");
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void shouldSampleLinesAndRectanglesAcrossScrollback(boolean rectangle) {
        var screen = new TerminalScreen(new TerminalSize(4, 2), 16);
        var parser = new TerminalParser(screen);
        parser.accept("abcdEF\r\n漢字".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        var capture = TerminalCapture.sample(screen, new TerminalCapture.Point(0, 1),
                new TerminalCapture.Point(1, 1), rectangle).orElseThrow();
        assertThat(capture.plainText(true, false)).isEqualTo(rectangle
                ? "b" + System.lineSeparator() + "F" : "bcdEF");
        screen.resize(new TerminalSize(5, 2));
        screen.setAlternateScreen(true);
        assertThat(capture.plainText(true, false)).isEqualTo(rectangle
                ? "b" + System.lineSeparator() + "F" : "bcdEF");
    }

    @Test
    void shouldRejectEvictedLinesAndIncludeWholeWideGlyph() {
        var screen = new TerminalScreen(new TerminalSize(4, 1), 1);
        var parser = new TerminalParser(screen);
        parser.accept("x\r\ny\r\n漢".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThat(TerminalCapture.sample(screen, new TerminalCapture.Point(0, 0),
                new TerminalCapture.Point(2, 0), false)).isEmpty();
        assertThat(TerminalCapture.sample(screen, new TerminalCapture.Point(2, 1),
                new TerminalCapture.Point(2, 1), false).orElseThrow().plainText(false, false)).isEqualTo("漢");
    }
}
