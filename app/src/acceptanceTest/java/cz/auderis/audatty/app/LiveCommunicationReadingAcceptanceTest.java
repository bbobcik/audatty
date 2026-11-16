package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.FixedWidthFonts;

import cz.auderis.audatty.app.diagnostics.RawCommunicationCaptureBuffer;
import cz.auderis.audatty.app.gui.diagnostics.LiveCommunicationDialog;
import org.junit.jupiter.api.Test;

import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JScrollPane;
import javax.swing.JTextPane;
import java.awt.Point;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static cz.auderis.audatty.app.GuiWorkspaceFixture.*;
import static org.assertj.core.api.Assertions.assertThat;

class LiveCommunicationReadingAcceptanceTest {
    @Test
    void shouldKeepTheReadingPositionAndSelectionThenResumeLive() throws Exception {
        try (var fixture = new Fixture()) {
            fixture.appendSmallPackets();
            await(() -> fixture.pane.getText().contains("TAIL"));
            edt(() -> {
                var document = fixture.pane.getStyledDocument();
                var font = document.getFont(document.getCharacterElement(0).getAttributes());
                assertThat(font.getFamily(java.util.Locale.ROOT)).isEqualTo("DejaVu Sans Mono");
                assertThat(font.getSize()).isEqualTo(12);
                assertThat(fixture.pane.getFontMetrics(font).charWidth('i'))
                        .isEqualTo(fixture.pane.getFontMetrics(font).charWidth('W'));
            });
            int selectionY = edt(() -> {
                var document = fixture.pane.getDocument();
                int start = document.getText(0, document.getLength()).indexOf("N010");
                fixture.pane.select(start, start + 4);
                return (int) fixture.pane.modelToView2D(start).getY();
            });
            var anchor = edt(() -> {
                fixture.view.getViewport().setViewPosition(new Point(0, Math.max(0, selectionY - 24)));
                return fixture.view.getViewport().getViewPosition();
            });
            fixture.append("NEXT");
            await(() -> fixture.pane.getText().contains("NEXT"));
            assertThat(edt(fixture.pane::getSelectedText)).isEqualTo("N010");
            assertThat(edt(() -> fixture.view.getViewport().getViewPosition())).isEqualTo(anchor);
            edt(() -> buttons(fixture.dialog).filter(button -> "Resume Live".equals(button.getText())).findFirst().orElseThrow().doClick(0));
            await(() -> {
                var bar = fixture.view.getVerticalScrollBar();
                return bar.getValue() + bar.getVisibleAmount() >= bar.getMaximum() - 2;
            });
            assertThat(edt(fixture.pane::getSelectedText)).isNull();

            edt(() -> fixture.dialog.setVisible(false));
            fixture.append("HIDE");
            edt(() -> assertThat(fixture.pane.getText()).doesNotContain("HIDE"));
            edt(() -> fixture.dialog.setVisible(true));
            await(() -> fixture.pane.getText().contains("HIDE"));
        }
    }

    @Test
    void shouldExplainWhenTheReadPositionWasEvicted() throws Exception {
        try (var fixture = new Fixture()) {
            fixture.appendSmallPackets();
            await(() -> fixture.pane.getText().contains("TAIL"));
            edt(() -> {
                fixture.pane.select(0, 20);
                fixture.view.getViewport().setViewPosition(new Point(0, 0));
            });
            for (int index = 0; index < 100; index++) fixture.append("X".repeat(1024));
            fixture.append("LAST");
            await(() -> fixture.pane.getText().contains("LAST"));
            assertThat(edt(() -> children(fixture.dialog).filter(JLabel.class::isInstance).map(JLabel.class::cast)
                    .map(JLabel::getText).anyMatch(text -> text.contains("Earlier output is no longer retained")))).isTrue();
            assertThat(edt(() -> fixture.view.getViewport().getViewPosition().y)).isZero();
        }
    }

    private static final class Fixture implements AutoCloseable {
        final RawCommunicationCaptureBuffer capture = new RawCommunicationCaptureBuffer(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), 200);
        final JFrame owner = edt(() -> new JFrame("Live communication fixture"));
        final LiveCommunicationDialog dialog = edt(() -> {
            owner.setSize(600, 400);
            owner.setVisible(true);
            var dialog = new LiveCommunicationDialog(owner, "fixture", capture, FixedWidthFonts.defaultFont(14));
            dialog.setSize(680, 350);
            dialog.setVisible(true);
            return dialog;
        });
        final JTextPane pane = edt(() -> children(dialog).filter(JTextPane.class::isInstance).map(JTextPane.class::cast).findFirst().orElseThrow());
        final JScrollPane view = edt(() -> children(dialog).filter(JScrollPane.class::isInstance).map(JScrollPane.class::cast).findFirst().orElseThrow());

        void appendSmallPackets() {
            for (int index = 0; index < 60; index++) append("N%03d".formatted(index));
            append("TAIL");
        }

        void append(String value) {
            capture.captureIncoming(value.getBytes(StandardCharsets.US_ASCII), true);
        }

        @Override public void close() {
            edt(() -> {
                dialog.dispose();
                owner.dispose();
            });
        }
    }
}
