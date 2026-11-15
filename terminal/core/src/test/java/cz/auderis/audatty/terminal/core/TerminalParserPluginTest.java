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

/**
 * Provides terminal parser plugin test behavior for terminal core code.
 */

class TerminalParserPluginTest {

    @Test
    void shouldKeepOsc8MetadataOnWideGlyphsAndInScrollback() {
        var screen = new TerminalScreen(new TerminalSize(8, 2), 4);
        var parser = new DefaultTerminalParserPlugin().createParser(screen, TerminalParserOptions.defaults(),
                TerminalSemanticEventListener.IGNORE, operation -> {});
        parser.accept("\u001B]8;id=fixture;https://example.test\u0007界A\u001B]8;;\u0007B\r\nnext\r\nlast"
                .getBytes(StandardCharsets.UTF_8));
        assertThat(screen.scrolledLineCount()).isEqualTo(1);
        var hyperlink = screen.lineCellAt(0, 0).hyperlink();
        assertThat(hyperlink).isEqualTo(new TerminalCell.Hyperlink("https://example.test", "fixture"));
        assertThat(screen.lineCellAt(1, 0).hyperlink()).isSameAs(hyperlink);
        assertThat(screen.lineCellAt(2, 0).hyperlink()).isSameAs(hyperlink);
        assertThat(screen.lineCellAt(3, 0).hyperlink()).isNull();
    }

    /**
     * Coordinates the unsupported string control cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> unsupportedStringControlCases() {
        return Stream.of(
                Arguments.of(TerminalStringControlKind.OSC, "\u001B]4;1;rgb:00/00/00\u0007"),
                Arguments.of(TerminalStringControlKind.OSC, "\u001B]4;1;rgb:00/00/00\u001B\\"),
                Arguments.of(TerminalStringControlKind.DCS, "\u001BPpayload\u001B\\"),
                Arguments.of(TerminalStringControlKind.APC, "\u001B_payload\u001B\\"),
                Arguments.of(TerminalStringControlKind.PM, "\u001B^payload\u001B\\"));
    }

    /**
     * Coordinates the limited string control cases helper behavior for the surrounding workflow.
     */
    private static Stream<Arguments> limitedStringControlCases() {
        return Stream.of(
                Arguments.of(TerminalStringControlKind.OSC, "\u001B]0;abcdef\u0007"),
                Arguments.of(TerminalStringControlKind.DCS, "\u001BPabcdef\u001B\\"),
                Arguments.of(TerminalStringControlKind.APC, "\u001B_abcdef\u001B\\"),
                Arguments.of(TerminalStringControlKind.PM, "\u001B^abcdef\u001B\\"));
    }

    /**
     * String controls whose payload contains byte 0x9C, which is a UTF-8
     * continuation byte and must not terminate the string.
     */
    private static Stream<Arguments> c1TerminatedStringControlCases() {
        return Stream.of(
                Arguments.of(TerminalStringControlKind.OSC, withStringTerminator(bytes("\u001B]4;title", 0x9C))),
                Arguments.of(TerminalStringControlKind.DCS, withStringTerminator(bytes("\u001BPpayload", 0x9C))),
                Arguments.of(TerminalStringControlKind.APC, withStringTerminator(bytes("\u001B_payload", 0x9C))),
                Arguments.of(TerminalStringControlKind.PM, withStringTerminator(bytes("\u001B^payload", 0x9C))));
    }

    private static byte[] withStringTerminator(byte[] payload) {
        byte[] result = java.util.Arrays.copyOf(payload, payload.length + 2);
        result[payload.length] = 0x1B;
        result[payload.length + 1] = '\\';
        return result;
    }

    /**
     * Coordinates the bytes helper behavior for the surrounding workflow.
     */
    private static byte[] bytes(String prefix, int controlByte) {
        byte[] prefixBytes = prefix.getBytes(StandardCharsets.UTF_8);
        byte[] result = new byte[prefixBytes.length + 1];
        System.arraycopy(prefixBytes, 0, result, 0, prefixBytes.length);
        result[result.length - 1] = (byte) controlByte;
        return result;
    }

    /**
     * Returns whether cancelled string control cases is true for the current state.
     */
    private static Stream<Arguments> cancelledStringControlCases() {
        return Stream.of(
                Arguments.of(bytes("\u001B]0;title", 0x18)),
                Arguments.of(bytes("\u001B]0;title", 0x1A)),
                Arguments.of(bytes("\u001BPpayload", 0x18)),
                Arguments.of(bytes("\u001B_payload", 0x18)),
                Arguments.of(bytes("\u001B^payload", 0x18)));
    }

    /**
     * Coordinates the should create default parser through plugin helper behavior for the surrounding workflow.
     */
    @Test
    void shouldCreateDefaultParserThroughPlugin() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(6, 1), 10);
        TerminalParserPlugin plugin = new DefaultTerminalParserPlugin();
        List<TerminalOperation> operations = new ArrayList<>();

        // When
        TerminalStreamParser parser = plugin.createParser(
                screen,
                TerminalParserOptions.defaults(),
                TerminalSemanticEventListener.IGNORE,
                operations::add);
        parser.accept("ok".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(plugin.id()).isEqualTo(DefaultTerminalParserPlugin.ID);
        assertThat(parser.screen()).isSameAs(screen);
        assertThat(screen.lineText(0)).isEqualTo("ok    ");
        assertThat(operations)
                .extracting(TerminalOperation::type)
                .containsExactly(TerminalOperationType.PRINT_TEXT);
        assertThat(operations)
                .map(operation -> operation.attribute("text"))
                .containsExactly("ok");
    }

    /**
     * Coordinates the should select default parser when preferred parser is unknown helper behavior for the surrounding workflow.
     */
    @Test
    void shouldSelectDefaultParserWhenPreferredParserIsUnknown() {
        // Given
        TerminalParserPluginRegistry registry = TerminalParserPluginRegistry.defaults();

        // When
        TerminalParserPlugin selected = registry.select("exotic-missing");

        // Then
        assertThat(selected.id()).isEqualTo(DefaultTerminalParserPlugin.ID);
    }

    /**
     * Coordinates the should report unsupported string controls helper behavior for the surrounding workflow.
     */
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
        assertThat(events).singleElement()
                          .satisfies(event -> {
                              assertThat(event.type()).isEqualTo(TerminalSemanticEventType.UNSUPPORTED_STRING_CONTROL);
                              assertThat(event.stringControlKind()).isEqualTo(expectedKind);
                          });
    }

    /**
     * Coordinates the should report string control limit once helper behavior for the surrounding workflow.
     */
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
        assertThat(events).singleElement()
                          .satisfies(event -> {
                              assertThat(event.type()).isEqualTo(TerminalSemanticEventType.PARSER_LIMIT_EXCEEDED);
                              assertThat(event.stringControlKind()).isEqualTo(expectedKind);
                              assertThat(event.payloadBytes()).isEqualTo(4);
                          });
    }

    /**
     * Coordinates the should terminate string controls with c1 st helper behavior for the surrounding workflow.
     */
    @ParameterizedTest
    @MethodSource("c1TerminatedStringControlCases")
    void shouldKeepC1StInsideStringControlPayload(TerminalStringControlKind expectedKind, byte[] sequence) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        // When
        parser.accept(wrapWithPrintableText(sequence));

        // Then
        assertThat(screen.lineText(0)).isEqualTo("AB      ");
        assertThat(events).singleElement()
                          .satisfies(event -> {
                              assertThat(event.type()).isEqualTo(TerminalSemanticEventType.UNSUPPORTED_STRING_CONTROL);
                              assertThat(event.stringControlKind()).isEqualTo(expectedKind);
                          });
    }

    /**
     * Coordinates the wrap with printable text helper behavior for the surrounding workflow.
     */
    private static byte[] wrapWithPrintableText(byte[] sequence) {
        byte[] result = new byte[sequence.length + 2];
        result[0] = 'A';
        System.arraycopy(sequence, 0, result, 1, sequence.length);
        result[result.length - 1] = 'B';
        return result;
    }

    /**
     * Coordinates the should cancel string controls with can and sub helper behavior for the surrounding workflow.
     */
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

    /**
     * Coordinates the should emit current directory event for osc7 helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitCurrentDirectoryEventForOsc7() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        // When
        parser.accept("\u001B]7;file://prod.example/srv/app\u0007".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(events).singleElement()
                          .satisfies(event -> {
                              assertThat(event.type()).isEqualTo(TerminalSemanticEventType.CURRENT_DIRECTORY);
                              assertThat(event.attributes())
                                      .containsEntry("uri", "file://prod.example/srv/app")
                                      .containsEntry("host", "prod.example")
                                      .containsEntry("path", "/srv/app");
                          });
    }

    /**
     * Coordinates the should emit shell integration marker for osc133 helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitShellIntegrationMarkerForOsc133() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        // When
        parser.accept("\u001B]133;D;3\u001B\\".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(events).singleElement()
                          .satisfies(event -> {
                              assertThat(event.type()).isEqualTo(TerminalSemanticEventType.SHELL_INTEGRATION_MARKER);
                              assertThat(event.attributes())
                                      .containsEntry("marker", "D")
                                      .containsEntry("parameters", "3");
                          });
    }

    @Test
    void shouldKeepCommandBoundariesWithoutRetainingCommandMetadata() {
        var screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        var parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        parser.accept(("\u001B]133;C;cmdline_url=private%20argument\u0007"
                + "\u001B]133;D;42;private-metadata\u0007"
                + "\u001B]133;D;invalid-status\u0007").getBytes(StandardCharsets.UTF_8));

        assertThat(events).extracting(event -> event.attributes().get("marker")).containsExactly("C", "D", "D");
        assertThat(events).extracting(event -> event.attributes().get("parameters")).containsExactly("", "42", "");
    }

    /**
     * Coordinates the should emit hyperlink events for osc8 helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitHyperlinkEventsForOsc8() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        // When
        parser.accept("\u001B]8;id=issue-1;https://example.test/ticket\u001B\\link\u001B]8;;\u001B\\".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(0)).isEqualTo("link    ");
        assertThat(events)
                .extracting(TerminalSemanticEvent::type)
                .containsExactly(TerminalSemanticEventType.HYPERLINK, TerminalSemanticEventType.HYPERLINK);
        assertThat(events.getFirst()
                         .attributes())
                .containsEntry("uri", "https://example.test/ticket")
                .containsEntry("id", "issue-1")
                .containsEntry("active", "true")
                .containsEntry("column", "0")
                .containsEntry("row", "0");
        assertThat(events.get(1)
                         .attributes())
                .containsEntry("uri", "")
                .containsEntry("active", "false")
                .containsEntry("column", "4")
                .containsEntry("row", "0");
    }

    /**
     * Coordinates the should emit clipboard request for osc52 helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitClipboardRequestForOsc52() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        // When
        parser.accept(("\u001B]52;c\nc;c2VjcmV0\u0007"
                + "\u001B]52;ccp;c2VjcmV0\u0007").getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(events).singleElement()
                          .satisfies(event -> {
                              assertThat(event.type()).isEqualTo(TerminalSemanticEventType.CLIPBOARD_REQUEST);
                              assertThat(event.attributes())
                                      .containsEntry("selection", "cp")
                                      .containsEntry("encodedBytes", "8")
                                      .containsEntry("encodedPayload", "c2VjcmV0");
                          });
    }

    /**
     * Coordinates the should emit normalized terminal operations helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitNormalizedTerminalOperations() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 2), 10);
        List<TerminalOperation> operations = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(
                screen,
                TerminalParserOptions.defaults(),
                TerminalSemanticEventListener.IGNORE,
                operations::add);

        // When
        parser.accept("A\r\n\u001B[2;3H\u001B[?2004h".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(operations)
                .extracting(TerminalOperation::type)
                .containsExactly(
                        TerminalOperationType.PRINT_TEXT,
                        TerminalOperationType.CONTROL,
                        TerminalOperationType.CONTROL,
                        TerminalOperationType.CURSOR_POSITION,
                        TerminalOperationType.MODE);
        assertThat(operations.getFirst()
                             .attributes()).containsEntry("text", "A");
        assertThat(operations.get(3)
                             .attributes())
                .containsEntry("column", "2")
                .containsEntry("row", "1");
        assertThat(operations.get(4)
                             .attributes())
                .containsEntry("name", "bracketed-paste")
                .containsEntry("enabled", "true");
    }

    /**
     * Coordinates the should replay style operations helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReplayStyleOperations() {
        // Given
        TerminalScreen parserScreen = new TerminalScreen(new TerminalSize(4, 1), 10);
        TerminalScreen replayScreen = new TerminalScreen(new TerminalSize(4, 1), 10);
        TerminalOperationApplier applier = new TerminalOperationApplier(replayScreen);
        List<TerminalOperation> operations = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(
                parserScreen,
                TerminalParserOptions.defaults(),
                TerminalSemanticEventListener.IGNORE,
                operation -> {
                    operations.add(operation);
                    applier.onTerminalOperation(operation);
                });

        // When
        parser.accept("\u001B[1;3;9;38;5;196;48;2;1;2;3mX\u001B[0mY".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(operations)
                .extracting(TerminalOperation::type)
                .containsExactly(
                        TerminalOperationType.STYLE,
                        TerminalOperationType.PRINT_TEXT,
                        TerminalOperationType.STYLE,
                        TerminalOperationType.PRINT_TEXT);
        assertThat(operations.getFirst()
                             .attributes())
                .containsEntry("bold", "true")
                .containsEntry("italic", "true")
                .containsEntry("strikethrough", "true")
                .containsEntry("foreground.type", "indexed")
                .containsEntry("foreground.index", "196")
                .containsEntry("background.type", "rgb")
                .containsEntry("background.red", "1")
                .containsEntry("background.green", "2")
                .containsEntry("background.blue", "3");
        assertThat(replayScreen.lineText(0)).isEqualTo(parserScreen.lineText(0));
        assertThat(replayScreen.cellAt(0, 0)
                               .style()).isEqualTo(parserScreen.cellAt(0, 0)
                                                               .style());
        assertThat(replayScreen.cellAt(1, 0)
                               .style()).isEqualTo(TerminalTextStyle.defaults());
    }

    /**
     * Coordinates the should replay character edit operations helper behavior for the surrounding workflow.
     */
    @Test
    void shouldReplayCharacterEditOperations() {
        // Given
        TerminalScreen parserScreen = new TerminalScreen(new TerminalSize(8, 1), 10);
        TerminalScreen replayScreen = new TerminalScreen(new TerminalSize(8, 1), 10);
        TerminalOperationApplier applier = new TerminalOperationApplier(replayScreen);
        List<TerminalOperation> operations = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(
                parserScreen,
                TerminalParserOptions.defaults(),
                TerminalSemanticEventListener.IGNORE,
                operation -> {
                    operations.add(operation);
                    applier.onTerminalOperation(operation);
                });

        // When
        parser.accept("abcdef\u001B[3G\u001B[2@\u001B[6G\u001B[P".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(operations)
                .extracting(TerminalOperation::type)
                .contains(
                        TerminalOperationType.INSERT_CHARACTERS,
                        TerminalOperationType.DELETE_CHARACTERS);
        assertThat(replayScreen.lineText(0)).isEqualTo(parserScreen.lineText(0));
        assertThat(replayScreen.lineText(0)).isEqualTo("ab  cef ");
    }

    /**
     * Coordinates the should emit terminal capability semantic events helper behavior for the surrounding workflow.
     */
    @Test
    void shouldEmitTerminalCapabilitySemanticEvents() {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(8, 1), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalStreamParser parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        // When
        parser.accept("\u001B[?1004h\u001B[5 q".getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(events)
                .extracting(TerminalSemanticEvent::type)
                .containsExactly(
                        TerminalSemanticEventType.TERMINAL_MODE_CHANGED,
                        TerminalSemanticEventType.CURSOR_SHAPE_CHANGED);
        assertThat(events.getFirst()
                         .attributes())
                .containsEntry("mode", "focus-reporting")
                .containsEntry("enabled", "true");
        assertThat(events.get(1)
                         .attributes()).containsEntry("shape", "BAR");
    }

}
