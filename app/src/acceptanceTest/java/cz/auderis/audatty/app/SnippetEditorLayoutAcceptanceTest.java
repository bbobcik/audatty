package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.editor.SnippetEditor;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.swing.JScrollPane;
import java.awt.Color;
import java.awt.Container;
import java.awt.image.BufferedImage;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.children;
import static cz.auderis.audatty.app.GuiWorkspaceFixture.edt;
import static org.assertj.core.api.Assertions.assertThat;

class SnippetEditorLayoutAcceptanceTest {
    @ParameterizedTest
    @ValueSource(floats = {1, 1.25F, 1.5F})
    void lineNumbersTrackTheTextRowsAfterScrolling(float scale) {
        edt(() -> {
            var editor = new SnippetEditor("Fixture", 5, 20, false);
            var area = editor.textArea();
            area.setFont(area.getFont().deriveFont(12F * scale));
            editor.load("Test\r\n".repeat(24));
            editor.setSize(360, 180);
            layout(editor);
            var scroll = children(editor).filter(JScrollPane.class::isInstance).map(JScrollPane.class::cast)
                    .findFirst().orElseThrow();
            var gutter = scroll.getRowHeader();
            scroll.getVerticalScrollBar().setValue(scroll.getVerticalScrollBar().getMaximum() / 2);
            assertThat(gutter.getViewPosition().y).isEqualTo(scroll.getViewport().getViewPosition().y).isPositive();
            var view = gutter.getView();
            var pixels = new BufferedImage(view.getWidth(), view.getHeight(), BufferedImage.TYPE_INT_ARGB);
            var graphics = pixels.createGraphics();
            graphics.setClip(0, 0, view.getWidth(), view.getHeight());
            try {
                view.paint(graphics);
            } finally {
                graphics.dispose();
            }
            int baseline = baseline(editor, 10);
            int height = area.getFontMetrics(area.getFont()).getHeight();
            assertThat(baseline(editor, 11) - baseline).isEqualTo(height);
            int bg = new Color(pixels.getRGB(0, baseline), true).getRGB();
            assertThat(java.util.stream.IntStream.range(baseline - height + 1, baseline)
                    .anyMatch(y -> java.util.stream.IntStream.range(1, view.getWidth() - 2)
                            .anyMatch(x -> pixels.getRGB(x, y) != bg))).isTrue();
        });
    }

    private static int baseline(SnippetEditor editor, int line) {
        try {
            var area = editor.textArea();
            return (int) Math.round(area.modelToView2D(area.getLineStartOffset(line)).getY())
                    + area.getFontMetrics(area.getFont()).getAscent();
        } catch (javax.swing.text.BadLocationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static void layout(Container container) {
        container.doLayout();
        for (var child : container.getComponents()) {
            if (child instanceof Container nested) layout(nested);
        }
    }
}
