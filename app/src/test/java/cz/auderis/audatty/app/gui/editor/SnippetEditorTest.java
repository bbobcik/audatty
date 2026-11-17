package cz.auderis.audatty.app.gui.editor;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.SwingUtilities;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;

import static cz.auderis.audatty.app.gui.editor.SnippetText.Transform.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SnippetEditorTest {
    @TempDir Path directory;

    @Test
    void preservesMixedSeparatorsThroughEditsConversionsAndUndo() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var editor = new SnippetEditor("Fixture", 5, 20, false);
            editor.load("a\r\nb\rc\n");
            assertThat(editor.textArea().getText()).isEqualTo("a\nb\nc\n");
            editor.textArea().insert("x\n", 2);
            assertThat(editor.text()).isEqualTo("a\r\nx\nb\rc\n");
            editor.textArea().getActionMap().get("snippet.undo").actionPerformed(null);
            assertThat(editor.text()).isEqualTo("a\r\nb\rc\n");
            editor.textArea().getActionMap().get("snippet.redo").actionPerformed(null);
            assertThat(editor.text()).isEqualTo("a\r\nx\nb\rc\n");
            assertThat(SnippetText.preferredEnding(SnippetText.split("a\rb\r\nc").endings())).isEqualTo("\r");
            assertThat(SnippetText.preferredEnding(SnippetText.split("a\rb\nc").endings())).isEqualTo("\n");
        });
    }

    @Test
    void joinsAdjacentCarriageReturnAndLineFeedAsOneDisplayedBreakAndCanUndo() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var editor = new SnippetEditor("Fixture", 5, 20, false);
            editor.load("first\rX\nthird");
            editor.textArea().replaceRange("", 6, 7);
            assertThat(editor.text()).isEqualTo("first\r\nthird");
            assertThat(editor.textArea().getText()).isEqualTo("first\nthird");
            editor.textArea().getActionMap().get("snippet.undo").actionPerformed(null);
            assertThat(editor.text()).isEqualTo("first\rX\nthird");
            assertThat(editor.textArea().getText()).isEqualTo("first\nX\nthird");
            editor.textArea().getActionMap().get("snippet.redo").actionPerformed(null);
            assertThat(editor.textArea().getText()).isEqualTo("first\nthird");
            editor.load("a\nb\nc\r");
            editor.textArea().append("\n");
            assertThat(editor.text()).isEqualTo("a\nb\nc\r\r\n");
            assertThat(editor.textArea().getText()).isEqualTo("a\nb\nc\n\n");
        });
    }

    @Test
    void transformationsKeepSelectionsAndFailWithoutReplacingText() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                var editor = new SnippetEditor("Fixture", 5, 20, false);
                editor.load("x\tword \r\n2  \n3 \r");
                editor.textArea().select(1, 2);
                editor.apply(EXPAND_TABS);
                assertThat(editor.text()).isEqualTo("x   word \r\n2  \n3 \r");
                editor.textArea().select(1, 3);
                editor.apply(TRIM_TRAILING);
                assertThat(editor.text()).isEqualTo("x   word\r\n2  \n3 \r");
                editor.apply(CRLF);
                assertThat(editor.text()).isEqualTo("x   word\r\n2  \r\n3 \r\n");
                editor.apply(REMOVE_FINAL_BREAK);
                assertThat(editor.text()).endsWith("3 ");
                editor.load("left ž right");
                editor.textArea().select(5, 6);
                editor.apply(ENCODE_BASE64);
                assertThat(editor.text()).isEqualTo("left xb4= right");
                editor.apply(DECODE_BASE64);
                assertThat(editor.text()).isEqualTo("left ž right");
                editor.load("%%%");
                assertThatThrownBy(() -> editor.apply(DECODE_BASE64)).isInstanceOf(IllegalArgumentException.class);
                assertThat(editor.text()).isEqualTo("%%%");
            } catch (CharacterCodingException failure) {
                throw new AssertionError(failure);
            }
        });
    }

    @Test
    void fileOperationsHonorCharsetBomAndOverwriteApproval() throws Exception {
        var file = directory.resolve("draft.txt");
        var utf8 = StandardCharsets.UTF_8;
        Files.write(file, new byte[]{(byte) 0xef, (byte) 0xbb, (byte) 0xbf, 'a', '\r', '\n'});
        assertThat(SnippetFiles.open(file, utf8)).isEqualTo("a\r\n");
        assertThatThrownBy(() -> SnippetFiles.open(file, StandardCharsets.UTF_16LE)).isInstanceOf(SnippetFiles.BomConflict.class);
        assertThatThrownBy(() -> SnippetFiles.save(file, "second", utf8, false)).isInstanceOf(FileAlreadyExistsException.class);
        assertThatThrownBy(() -> SnippetFiles.save(file, "ž", StandardCharsets.ISO_8859_1, true))
                .isInstanceOf(CharacterCodingException.class);
        assertThat(SnippetFiles.open(file, utf8)).isEqualTo("a\r\n");
        SnippetFiles.save(file, "ž\r", utf8, true);
        assertThat(Files.readAllBytes(file)).isEqualTo("ž\r".getBytes(utf8));
        assertThatThrownBy(() -> SnippetText.decode(new byte[]{(byte) 0xff}, utf8)).isInstanceOf(CharacterCodingException.class);
    }

    @Test
    void trimmingDoesNotRemoveLargeInternalWhitespaceRuns() throws Exception {
        String line = " ".repeat(65_536) + "x";
        assertThat(SnippetText.transform(TRIM_TRAILING, line + " \t\r\n x\t", StandardCharsets.UTF_8, "\n", 0))
                .isEqualTo(line + "\r\n x");
    }

    @Test
    void addsASeparateFinalBreakAfterALoneCarriageReturn() throws Exception {
        assertThat(SnippetText.transform(ADD_FINAL_BREAK, "a\nb\nc\r", StandardCharsets.UTF_8, "\n", 0))
                .isEqualTo("a\nb\nc\r\r\n");
    }

    @Test
    void copiesAndPastesTheExactSelectionThroughTheTextTransferHandler() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                var source = new SnippetEditor("Source", 5, 20, false);
                var destination = new SnippetEditor("Destination", 5, 20, false);
                source.load("a\r\nb\rc\n");
                var area = source.textArea();
                area.select(1, 5);
                var clipboard = new java.awt.datatransfer.Clipboard("Fixture");
                area.getTransferHandler().exportToClipboard(area, clipboard, javax.swing.TransferHandler.COPY);
                var value = clipboard.getContents(null);
                assertThat(value.getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor)).isEqualTo("\r\nb\rc");
                var target = destination.textArea();
                assertThat(target.getTransferHandler().importData(new javax.swing.TransferHandler.TransferSupport(target, value))).isTrue();
                assertThat(destination.text()).isEqualTo("\r\nb\rc");
            } catch (java.io.IOException | java.awt.datatransfer.UnsupportedFlavorException failure) {
                throw new AssertionError(failure);
            }
        });
    }
}
