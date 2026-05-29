package cz.auderis.audatty.terminal.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class TerminalParserPluginTest {

    @Test
    void shouldCreateDefaultParserThroughPlugin() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(6, 1), 10);
        TerminalParserPlugin plugin = new DefaultTerminalParserPlugin();

        // When
        TerminalStreamParser parser = plugin.createParser(
                screen,
                TerminalParserOptions.defaults(),
                TerminalSemanticEventListener.IGNORE);
        parser.accept("ok".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(plugin.id()).isEqualTo(DefaultTerminalParserPlugin.ID);
        assertThat(parser.screen()).isSameAs(screen);
        assertThat(screen.lineText(0)).isEqualTo("ok    ");
    }

    @Test
    void shouldSelectDefaultParserWhenPreferredParserIsUnknown() {
        // Given
        TerminalParserPluginRegistry registry = TerminalParserPluginRegistry.defaults();

        // When
        TerminalParserPlugin selected = registry.select("exotic-missing");

        // Then
        assertThat(selected.id()).isEqualTo(DefaultTerminalParserPlugin.ID);
    }

    @ParameterizedTest
    @MethodSource("unsupportedStringControlCases")
    void shouldReportUnsupportedStringControls(TerminalStringControlKind expectedKind, String sequence) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        // When
        parser.accept(("A" + sequence + "B").getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(0)).isEqualTo("AB      ");
        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.type()).isEqualTo(TerminalSemanticEventType.UNSUPPORTED_STRING_CONTROL);
            assertThat(event.stringControlKind()).isEqualTo(expectedKind);
        });
    }

    @ParameterizedTest
    @MethodSource("limitedStringControlCases")
    void shouldReportStringControlLimitOnce(TerminalStringControlKind expectedKind, String sequence) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(screen, new TerminalParserOptions(3), events::add);

        // When
        parser.accept(("A" + sequence + "B").getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(0)).isEqualTo("AB      ");
        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.type()).isEqualTo(TerminalSemanticEventType.PARSER_LIMIT_EXCEEDED);
            assertThat(event.stringControlKind()).isEqualTo(expectedKind);
            assertThat(event.payloadBytes()).isEqualTo(4);
        });
    }

    @ParameterizedTest
    @MethodSource("c1TerminatedStringControlCases")
    void shouldTerminateStringControlsWithC1St(TerminalStringControlKind expectedKind, byte[] sequence) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        // When
        parser.accept(wrapWithPrintableText(sequence));

        // Then
        assertThat(screen.lineText(0)).isEqualTo("AB      ");
        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.type()).isEqualTo(TerminalSemanticEventType.UNSUPPORTED_STRING_CONTROL);
            assertThat(event.stringControlKind()).isEqualTo(expectedKind);
        });
    }

    @ParameterizedTest
    @MethodSource("cancelledStringControlCases")
    void shouldCancelStringControlsWithCanAndSub(byte[] sequence) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        // When
        parser.accept(wrapWithPrintableText(sequence));

        // Then
        assertThat(screen.lineText(0)).isEqualTo("AB      ");
        assertThat(events).isEmpty();
    }

    @Test
    void shouldEmitCurrentDirectoryEventForOsc7() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        // When
        parser.accept("\u001B]7;file://prod.example/srv/app\u0007".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.type()).isEqualTo(TerminalSemanticEventType.CURRENT_DIRECTORY);
            assertThat(event.attributes())
                    .containsEntry("uri", "file://prod.example/srv/app")
                    .containsEntry("host", "prod.example")
                    .containsEntry("path", "/srv/app");
        });
    }

    @Test
    void shouldEmitShellIntegrationMarkerForOsc133() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        // When
        parser.accept("\u001B]133;D;3\u001B\\".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.type()).isEqualTo(TerminalSemanticEventType.SHELL_INTEGRATION_MARKER);
            assertThat(event.attributes())
                    .containsEntry("marker", "D")
                    .containsEntry("parameters", "3");
        });
    }

    private static Stream<Arguments> unsupportedStringControlCases() {
        return Stream.of(
                Arguments.of(TerminalStringControlKind.OSC, "\u001B]0;title\u0007"),
                Arguments.of(TerminalStringControlKind.OSC, "\u001B]0;title\u001B\\"),
                Arguments.of(TerminalStringControlKind.DCS, "\u001BPpayload\u001B\\"),
                Arguments.of(TerminalStringControlKind.APC, "\u001B_payload\u001B\\"),
                Arguments.of(TerminalStringControlKind.PM, "\u001B^payload\u001B\\"));
    }

    private static Stream<Arguments> limitedStringControlCases() {
        return Stream.of(
                Arguments.of(TerminalStringControlKind.OSC, "\u001B]0;abcdef\u0007"),
                Arguments.of(TerminalStringControlKind.DCS, "\u001BPabcdef\u001B\\"),
                Arguments.of(TerminalStringControlKind.APC, "\u001B_abcdef\u001B\\"),
                Arguments.of(TerminalStringControlKind.PM, "\u001B^abcdef\u001B\\"));
    }

    private static Stream<Arguments> c1TerminatedStringControlCases() {
        return Stream.of(
                Arguments.of(TerminalStringControlKind.OSC, bytes("\u001B]0;title", 0x9C)),
                Arguments.of(TerminalStringControlKind.DCS, bytes("\u001BPpayload", 0x9C)),
                Arguments.of(TerminalStringControlKind.APC, bytes("\u001B_payload", 0x9C)),
                Arguments.of(TerminalStringControlKind.PM, bytes("\u001B^payload", 0x9C)));
    }

    private static Stream<Arguments> cancelledStringControlCases() {
        return Stream.of(
                Arguments.of(bytes("\u001B]0;title", 0x18)),
                Arguments.of(bytes("\u001B]0;title", 0x1A)),
                Arguments.of(bytes("\u001BPpayload", 0x18)),
                Arguments.of(bytes("\u001B_payload", 0x18)),
                Arguments.of(bytes("\u001B^payload", 0x18)));
    }

    private static byte[] wrapWithPrintableText(byte[] sequence) {
        byte[] result = new byte[sequence.length + 2];
        result[0] = 'A';
        System.arraycopy(sequence, 0, result, 1, sequence.length);
        result[result.length - 1] = 'B';
        return result;
    }

    private static byte[] bytes(String prefix, int controlByte) {
        byte[] prefixBytes = prefix.getBytes(StandardCharsets.UTF_8);
        byte[] result = new byte[prefixBytes.length + 1];
        System.arraycopy(prefixBytes, 0, result, 0, prefixBytes.length);
        result[result.length - 1] = (byte) controlByte;
        return result;
    }

}
