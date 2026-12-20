package cz.auderis.audatty.app;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import cz.auderis.audatty.terminal.core.TerminalCapture;
import cz.auderis.audatty.terminal.core.TerminalCell;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import cz.auderis.audatty.terminal.core.TerminalTextStyle;
import cz.auderis.audatty.terminal.swing.TerminalPanel;
import cz.auderis.audatty.terminal.swing.TerminalPanel.CaptureArea;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

class TerminalCaptureOutputTest {
    @ParameterizedTest
    @CsvSource({"80,10000,false", "120,10000,true"})
    void exportsAllRetainedHistoryBeyondThePreview(int columns, int historyRows, boolean rich, @TempDir Path directory) throws Exception {
        var terminal = new TerminalPanel(new TerminalScreen(new TerminalSize(columns, 2), historyRows));
        printHistory(terminal, historyRows);
        assertThat(terminal.screen().scrollbackSize()).isEqualTo(historyRows);
        var captures = TerminalCaptureDialog.captureScreenSources(terminal);
        assertThat(captures.keySet()).containsExactly(CaptureArea.VIEWPORT, CaptureArea.SCROLLBACK);
        var capture = captures.get(CaptureArea.SCROLLBACK);
        var output = new TerminalCaptureOutput(capture, false, true);
        var preview = output.preview();
        assertThat(preview.truncated()).isTrue();
        assertThat(preview.text()).startsWith("earliest").doesNotContain("last");

        var file = directory.resolve(rich ? "capture.html" : "capture.txt");
        output.export(file, rich);
        var exported = Files.readString(file);
        assertThat(exported.lines()).hasSize(historyRows + 2);
        assertThat(exported).contains("earliest", "live", "last");
        assertThat(output.clipboardText(rich)).isEqualTo(exported);
    }

    @Test
    void exportsTwoHundredThousandRetainedRows(@TempDir Path directory) throws Exception {
        int historyRows = 200_000;
        var terminal = new TerminalPanel(new TerminalScreen(new TerminalSize(120, 2), historyRows));
        printHistory(terminal, historyRows);
        assertThat(terminal.screen().scrollbackSize()).isEqualTo(historyRows);
        var capture = TerminalCaptureDialog.captureScreenSources(terminal).get(CaptureArea.SCROLLBACK);
        var file = directory.resolve("large.txt");
        new TerminalCaptureOutput(capture, false, false).export(file, false);

        try (var reader = Files.newBufferedReader(file)) {
            assertThat(reader.readLine()).isEqualTo("earliest");
            for (int index = 1; index < historyRows; index++) reader.readLine();
            assertThat(reader.readLine()).isEqualTo("live");
            assertThat(reader.readLine()).isEqualTo("last");
            assertThat(reader.readLine()).isNull();
        }
    }

    @Test
    void preservesAnExistingExportDestination(@TempDir Path directory) throws Exception {
        var capture = new TerminalCapture(List.of(new TerminalCapture.Row(List.of(new TerminalCell('x')), false)));
        var output = new TerminalCaptureOutput(capture, false, false);
        var file = Files.writeString(directory.resolve("existing.txt"), "previous export");

        assertThatThrownBy(() -> output.export(file, false)).isInstanceOf(FileAlreadyExistsException.class);
        assertThat(Files.readString(file)).isEqualTo("previous export");
        try (var files = Files.list(directory)) {
            assertThat(files.toList()).containsExactly(file);
        }
    }

    @Test
    void reportsTheClipboardLimitAndPointsToExport() {
        var cell = new TerminalCell("visible".repeat(9), 1, TerminalTextStyle.defaults());
        var line = new TerminalCapture.Row(List.of(cell), true);
        var capture = new TerminalCapture(java.util.Collections.nCopies(270_000, line));
        var output = new TerminalCaptureOutput(capture, true, true);
        var failure = catchThrowable(() -> output.clipboardText(false));
        assertThat(failure).isInstanceOf(TerminalCaptureOutput.TextLimitReached.class);

        var logger = (Logger) LoggerFactory.getLogger(TerminalCaptureDialog.class);
        var events = new ListAppender<ILoggingEvent>();
        events.start();
        logger.addAppender(events);
        try {
            var guidance = TerminalCaptureDialog.copyFailureGuidance(new ExecutionException(failure));
            assertThat(guidance).contains("too large to copy", "Export");
            assertThat(events.list).extracting(ILoggingEvent::getFormattedMessage).singleElement()
                    .asString().contains("reason=CLIPBOARD_CAPTURE_LIMIT", guidance);
        } finally {
            logger.detachAppender(events);
            events.stop();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void offersOnlyCurrentScreenWhenThereIsNoCapturableHistory(boolean alternate) {
        var terminal = new TerminalPanel(new TerminalScreen(new TerminalSize(80, 2), 1_000));
        if (alternate) {
            printHistory(terminal, 1);
            terminal.screen().setAlternateScreen(true);
        }

        var result = TerminalCaptureDialog.captureScreenSources(terminal);
        assertThat(result.keySet()).containsExactly(CaptureArea.VIEWPORT);
    }

    private static void printHistory(TerminalPanel terminal, int historyRows) {
        String text = "earliest\r\n" + "line\r\n".repeat(historyRows - 1) + "live\r\nlast";
        terminal.acceptOutput(text.getBytes(StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void keepsPlainAndRichCaptureOutputPortable(boolean preserveSpaces) throws Exception {
        var bold = TerminalTextStyle.defaults().withBold(true);
        var blank = new TerminalCell(' ');
        var capture = new TerminalCapture(List.of(
                new TerminalCapture.Row(List.of(new TerminalCell('a'), new TerminalCell('<', bold),
                        new TerminalCell('&', bold), new TerminalCell('>', bold), blank), false),
                new TerminalCapture.Row(List.of(new TerminalCell('č'), blank, blank, blank, blank), false)));

        assertThat(capture.plainText(false, preserveSpaces).getBytes(StandardCharsets.UTF_8))
                .containsExactly(("a<&>" + (preserveSpaces ? " " : "") + System.lineSeparator()
                        + "č" + (preserveSpaces ? "    " : "")).getBytes(StandardCharsets.UTF_8));
        assertThat(new TerminalCaptureOutput(capture, false, preserveSpaces).clipboardText(true).getBytes(StandardCharsets.UTF_8))
                .containsExactly(("<!doctype html><meta charset=\"utf-8\"><pre>a<b>&lt;</b><b>&amp;</b><b>&gt;</b>"
                        + (preserveSpaces ? " " : "") + "\nč" + (preserveSpaces ? "    " : "") + "</pre>")
                        .getBytes(StandardCharsets.UTF_8));
    }
}
