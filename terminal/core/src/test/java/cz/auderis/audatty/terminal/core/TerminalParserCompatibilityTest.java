package cz.auderis.audatty.terminal.core;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies DEC/xterm state-machine details, modes, charsets, and host replies
 * of {@link TerminalParser}.
 */
class TerminalParserCompatibilityTest {

    private static final String ESC = "\u001B";
    private static final String CSI = ESC + "[";

    static Stream<Arguments> screenCases() {
        return Stream.of(
                Arguments.of("private > m is not SGR", CSI + ">4;2mX", 0, "X         "),
                Arguments.of("CSI ? u is not restore cursor", CSI + "2;3H" + ESC + "7" + CSI + "1;1H" + CSI + "?uX", 0, "X         "),
                Arguments.of("C0 executes inside CSI", "abc" + CSI + "\rCX", 0, "aXc       "),
                Arguments.of("ESC aborts CSI", "ab" + CSI + "31" + CSI + "1GX", 0, "Xb        "),
                Arguments.of("CAN cancels CSI", "ab" + CSI + "1\u0018X", 0, "abX       "),
                Arguments.of("UTF-8 continuation 0x9C is text", "Ĝ!", 0, "Ĝ!        "),
                Arguments.of("DEC special graphics", ESC + "(0qx" + ESC + "(Bq", 0, "─│q       "),
                Arguments.of("SO and SI switch G1", ESC + ")0\u000Eqlk\u000Fq", 0, "─┌┐q      "),
                Arguments.of("REP repeats last character", "a" + CSI + "3b", 0, "aaaa      "),
                Arguments.of("REP repeats translated graphic", ESC + "(0q" + CSI + "2b", 0, "───       "),
                Arguments.of("RIS clears screen", "abc" + ESC + "cY", 0, "Y         "),
                Arguments.of("IRM inserts", "abc" + CSI + "1G" + CSI + "4hX", 0, "Xabc      "),
                Arguments.of("DECSTR clears insert mode", "abc" + CSI + "4h" + CSI + "!p" + CSI + "1GX", 0, "Xbc       "),
                Arguments.of("DECAWM off overwrites last column", CSI + "?7l0123456789AB", 0, "012345678B"),
                Arguments.of("DECAWM on wraps", "0123456789AB", 1, "AB        "),
                Arguments.of("DECOM positions inside margins", CSI + "2;3r" + CSI + "?6h" + CSI + "1;1HX", 1, "X         "),
                Arguments.of("HTS and TBC tab stops", CSI + "3g" + CSI + "5G" + ESC + "H" + CSI + "1G\tX", 0, "    X     "),
                Arguments.of("CBT moves to previous stop", CSI + "10G" + CSI + "ZX", 0, "        X "),
                Arguments.of("CHT moves to next stop", CSI + "1IX", 0, "        X "),
                Arguments.of("1049 restores cursor", "ab" + CSI + "?1049hZZ" + CSI + "?1049lc", 0, "abc       "),
                Arguments.of("DECALN fills screen", ESC + "#8", 3, "EEEEEEEEEE"),
                Arguments.of("C1 code point from UTF-8 is ignored", "a\u0085b", 0, "ab        "));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("screenCases")
    void shouldApplyOutputToScreen(String scenario, String output, int row, String expectedLine) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(10, 4), 10);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept(output.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(screen.lineText(row)).isEqualTo(expectedLine);
    }

    static Stream<Arguments> styleCases() {
        return Stream.of(
                Arguments.of("colon RGB with colorspace", CSI + "38:2::10:20:30mX",
                        check(TerminalTextStyle::foreground, TerminalColor.rgb(10, 20, 30))),
                Arguments.of("colon RGB without colorspace", CSI + "38:2:10:20:30mX",
                        check(TerminalTextStyle::foreground, TerminalColor.rgb(10, 20, 30))),
                Arguments.of("semicolon RGB", CSI + "48;2;1;2;3mX",
                        check(TerminalTextStyle::background, TerminalColor.rgb(1, 2, 3))),
                Arguments.of("colon indexed background", CSI + "48:5:200mX",
                        check(TerminalTextStyle::background, TerminalColor.indexed(200))),
                Arguments.of("underline color does not leak", CSI + "58;2;1;2;3;1mX",
                        check(TerminalTextStyle::bold, true)),
                Arguments.of("curly underline", CSI + "4:3mX", check(TerminalTextStyle::underlineStyle, TerminalUnderlineStyle.CURLY)),
                Arguments.of("underline off by 4:0", CSI + "4m" + CSI + "4:0mX", check(TerminalTextStyle::underline, false)),
                Arguments.of("double underline", CSI + "21mX", check(TerminalTextStyle::underlineStyle, TerminalUnderlineStyle.DOUBLE)),
                Arguments.of("blink", CSI + "5mX", check(TerminalTextStyle::blink, true)),
                Arguments.of("conceal", CSI + "8mX", check(TerminalTextStyle::invisible, true)),
                Arguments.of("reveal", CSI + "8;28mX", check(TerminalTextStyle::invisible, false)),
                Arguments.of("overline", CSI + "53mX", check(TerminalTextStyle::overline, true)),
                Arguments.of("save cursor keeps attributes", CSI + "1m" + ESC + "7" + CSI + "0m" + ESC + "8X", check(TerminalTextStyle::bold, true)),
                Arguments.of("ESC aborts SGR", CSI + "31" + CSI + "1mX", check(TerminalTextStyle::foreground, TerminalColor.defaults())));
    }

    private static Function<TerminalTextStyle, Boolean> check(Function<TerminalTextStyle, Object> accessor, Object expected) {
        return style -> expected.equals(accessor.apply(style));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("styleCases")
    void shouldApplyStyle(String scenario, String output, Function<TerminalTextStyle, Boolean> expectation) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(10, 4), 10);
        TerminalParser parser = new TerminalParser(screen);

        // When
        parser.accept(output.getBytes(StandardCharsets.UTF_8));

        // Then
        TerminalTextStyle style = screen.cellAt(0, 0)
                                        .style();
        assertThat(expectation.apply(style)).as("style %s", style)
                                            .isTrue();
    }

    static Stream<Arguments> replyCases() {
        return Stream.of(
                Arguments.of("DA1", CSI + "c", TerminalParser.PRIMARY_DEVICE_ATTRIBUTES),
                Arguments.of("DA1 explicit zero", CSI + "0c", TerminalParser.PRIMARY_DEVICE_ATTRIBUTES),
                Arguments.of("DA2", CSI + ">c", TerminalParser.SECONDARY_DEVICE_ATTRIBUTES),
                Arguments.of("XTVERSION", CSI + ">q", TerminalParser.TERMINAL_VERSION),
                Arguments.of("DSR status", CSI + "5n", CSI + "0n"),
                Arguments.of("CPR", CSI + "3;4H" + CSI + "6n", CSI + "3;4R"),
                Arguments.of("DEC CPR", CSI + "3;4H" + CSI + "?6n", CSI + "?3;4R"),
                Arguments.of("CPR in origin mode", CSI + "2;4r" + CSI + "?6h" + CSI + "2;5H" + CSI + "6n", CSI + "2;5R"),
                Arguments.of("DECRQM reset private mode", CSI + "?2004$p", CSI + "?2004;2$y"),
                Arguments.of("DECRQM set private mode", CSI + "?2004h" + CSI + "?2004$p", CSI + "?2004;1$y"),
                Arguments.of("DECRQM unknown private mode", CSI + "?9999$p", CSI + "?9999;0$y"),
                Arguments.of("DECRQM ANSI insert mode", CSI + "4h" + CSI + "4$p", CSI + "4;1$y"),
                Arguments.of("text area size", CSI + "18t", CSI + "8;4;10t"),
                Arguments.of("OSC 11 query with BEL", ESC + "]11;?\u0007", ESC + "]11;rgb:1010/2020/3030\u0007"),
                Arguments.of("OSC 10 query with ST", ESC + "]10;?" + ESC + "\\", ESC + "]10;rgb:1010/2020/3030" + ESC + "\\"),
                Arguments.of("DECID", ESC + "Z", TerminalParser.PRIMARY_DEVICE_ATTRIBUTES),
                Arguments.of("no reply for SGR", CSI + "1m", ""));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("replyCases")
    void shouldAnswerHostQueries(String scenario, String output, String expectedReply) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(10, 4), 10);
        ByteArrayOutputStream replies = new ByteArrayOutputStream();
        TerminalHostResponder responder = new TerminalHostResponder() {
            @Override
            public void reply(byte[] bytes) {
                replies.writeBytes(bytes);
            }

            @Override
            public Optional<TerminalColor.Rgb> dynamicColor(int oscCode) {
                return Optional.of(new TerminalColor.Rgb(0x10, 0x20, 0x30));
            }
        };
        TerminalParser parser = new TerminalParser(
                screen,
                TerminalParserOptions.defaults(),
                TerminalSemanticEventListener.IGNORE,
                TerminalOperationListener.IGNORE,
                responder);

        // When
        parser.accept(output.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(replies.toString(StandardCharsets.UTF_8)).isEqualTo(expectedReply);
    }

    static Stream<Arguments> semanticCases() {
        return Stream.of(
                Arguments.of("OSC 2 window title", ESC + "]2;build Ĝ\u0007", TerminalSemanticEventType.TITLE_CHANGED, "build Ĝ"),
                Arguments.of("OSC 0 title strips controls", ESC + "]0;a\u0001b" + ESC + "\\", TerminalSemanticEventType.TITLE_CHANGED, "ab"),
                Arguments.of("BEL", "x\u0007", TerminalSemanticEventType.BELL, ""),
                Arguments.of("OSC terminated by BEL is not a bell", ESC + "]2;t\u0007", TerminalSemanticEventType.TITLE_CHANGED, "t"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("semanticCases")
    void shouldEmitTitleAndBellEvents(String scenario, String output, TerminalSemanticEventType expectedType, String expectedTitle) {
        // Given
        TerminalScreen screen = new TerminalScreen(new TerminalSize(10, 4), 10);
        List<TerminalSemanticEvent> events = new ArrayList<>();
        TerminalParser parser = new TerminalParser(screen, TerminalParserOptions.defaults(), events::add);

        // When
        parser.accept(output.getBytes(StandardCharsets.UTF_8));

        // Then
        assertThat(events).singleElement()
                          .satisfies(event -> {
                              assertThat(event.type()).isEqualTo(expectedType);
                              assertThat(event.attributes()
                                              .getOrDefault("title", "")).isEqualTo(expectedTitle);
                          });
    }
}
