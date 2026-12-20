package cz.auderis.audatty.app;

import cz.auderis.audatty.terminal.core.TerminalCapture;
import cz.auderis.audatty.terminal.core.TerminalCell;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** Formats a stable capture for a short preview, the clipboard, or a full file export. */
record TerminalCaptureOutput(TerminalCapture capture, boolean join, boolean preserveSpaces) {
    private static final int PREVIEW_CHARACTERS = 65_536;
    private static final int CLIPBOARD_CHARACTERS = 16 * 1024 * 1024;

    record Preview(String text, boolean truncated) {}

    Preview preview() {
        var text = new LimitedText(PREVIEW_CHARACTERS);
        try {
            write(text, false);
            return new Preview(text.toString(), false);
        } catch (TextLimitReached truncated) {
            return new Preview(text.toString(), true);
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
    }

    String clipboardText(boolean rich) throws IOException {
        var text = new LimitedText(CLIPBOARD_CHARACTERS);
        write(text, rich);
        return text.toString();
    }

    void export(Path destination, boolean rich) throws IOException {
        var target = destination.toAbsolutePath();
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) throw new FileAlreadyExistsException(target.toString());
        var staging = Files.createTempFile(target.getParent(), ".audatty-capture-", ".tmp");
        try {
            try (var writer = Files.newBufferedWriter(staging)) {
                write(writer, rich);
            }
            Files.move(staging, target);
        } catch (IOException | RuntimeException failure) {
            try {
                Files.deleteIfExists(staging);
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private void write(Appendable output, boolean rich) throws IOException {
        if (rich) writeHtml(output);
        else capture.writePlainText(output, join, preserveSpaces);
    }

    private void writeHtml(Appendable output) throws IOException {
        output.append("<!doctype html><meta charset=\"utf-8\"><pre>");
        for (int index = 0; index < capture.rows().size(); index++) {
            var row = capture.rows().get(index);
            int count = row.cells().size();
            if (!preserveSpaces) {
                while (count > 0 && TerminalCapture.visibleText(row.cells().get(count - 1)).isBlank()) count--;
            }
            for (int cellIndex = 0; cellIndex < count; cellIndex++) {
                var cell = row.cells().get(cellIndex);
                if (cell.width() != 0) appendStyled(output, cell);
            }
            if (index + 1 < capture.rows().size() && !(join && row.softWrapped())) output.append('\n');
        }
        output.append("</pre>");
    }

    private static void appendStyled(Appendable output, TerminalCell cell) throws IOException {
        var style = cell.style();
        if (style.bold()) output.append("<b>");
        if (style.italic()) output.append("<i>");
        if (style.underline()) output.append("<u>");
        if (style.strikethrough()) output.append("<s>");
        output.append(TerminalCapture.visibleText(cell).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
        if (style.strikethrough()) output.append("</s>");
        if (style.underline()) output.append("</u>");
        if (style.italic()) output.append("</i>");
        if (style.bold()) output.append("</b>");
    }

    static final class TextLimitReached extends IOException {
        private static final long serialVersionUID = 1L;
    }

    private static final class LimitedText implements Appendable {
        private final StringBuilder text = new StringBuilder();
        private final int limit;

        private LimitedText(int limit) { this.limit = limit; }

        @Override public Appendable append(CharSequence value) throws IOException {
            return append(value, 0, value.length());
        }

        @Override public Appendable append(CharSequence value, int start, int end) throws IOException {
            int available = limit - text.length();
            int keptEnd = Math.min(end, start + available);
            if (keptEnd < end && keptEnd > start && Character.isHighSurrogate(value.charAt(keptEnd - 1))) keptEnd--;
            text.append(value, start, keptEnd);
            if (keptEnd < end) throw new TextLimitReached();
            return this;
        }

        @Override public Appendable append(char value) throws IOException {
            if (text.length() == limit) throw new TextLimitReached();
            text.append(value);
            return this;
        }

        @Override public String toString() { return text.toString(); }
    }
}
