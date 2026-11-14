package cz.auderis.audatty.terminal.swing;

import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.awt.Color;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies how {@link TerminalPanel} surfaces host replies, titles, bells, and
 * the extended color palette.
 */
class TerminalPanelHostIntegrationTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(textBlock = """
            primary device attributes, '\u001B[c',      '\u001B[?62;22c'
            background color query,    '\u001B]11;?\u0007', '\u001B]11;rgb:0000/0000/0000\u0007'
            """)
    void shouldEmitHostRepliesAsTerminalReplyInput(String scenario, String output, String expectedReply) {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 3), 10));
        List<TerminalInputSource> sources = new ArrayList<>();
        List<String> replies = new ArrayList<>();
        panel.addInputListener(new TerminalInputListener() {
            @Override
            public void onInput(byte[] bytes) {
            }

            @Override
            public void onInput(TerminalInputSource source, byte[] bytes) {
                sources.add(source);
                replies.add(new String(bytes, StandardCharsets.UTF_8));
            }
        });

        // When
        panel.acceptOutput(output.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(sources).containsExactly(TerminalInputSource.TERMINAL_REPLY);
        assertThat(replies).containsExactly(expectedReply);
    }

    @Test
    void shouldNotifyTitleListenersForWindowTitleOnly() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 3), 10));
        List<String> titles = new ArrayList<>();
        panel.addTitleListener(titles::add);

        // When
        panel.acceptOutput("\u001B]1;icon\u0007\u001B]2;window\u0007\u001B]0;both\u0007".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(titles).containsExactly("window", "both");
        assertThat(panel.title()).isEqualTo("both");
    }

    @Test
    void shouldFlashAndNotifyOnBell() {
        // Given
        TerminalPanel panel = new TerminalPanel(new TerminalScreen(new TerminalSize(10, 3), 10));
        List<String> bells = new ArrayList<>();
        panel.addBellListener(() -> bells.add("bell"));

        // When
        panel.acceptOutput("\u0007".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(bells).containsExactly("bell");
        assertThat(panel.bellFlashActive()).isTrue();
    }

    @ParameterizedTest(name = "index {0}")
    @CsvSource(textBlock = """
            1,   205, 49,  49
            16,  0,   0,   0
            196, 255, 0,   0
            231, 255, 255, 255
            232, 8,   8,   8
            255, 238, 238, 238
            """)
    void shouldResolveXtermPalette(int index, int red, int green, int blue) {
        // When
        Color color = TerminalScreenPainter.paletteColor(index);

        // Then
        assertThat(color).isEqualTo(new Color(red, green, blue));
    }
}
