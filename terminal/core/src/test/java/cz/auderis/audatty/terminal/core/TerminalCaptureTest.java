package cz.auderis.audatty.terminal.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class TerminalCaptureTest {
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
