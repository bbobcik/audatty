package cz.auderis.audatty.app.session;

import cz.auderis.audatty.terminal.core.TerminalParser;
import cz.auderis.audatty.terminal.core.TerminalParserOptions;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSemanticEventType;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class CommandRangesTest {
    @ParameterizedTest
    @ValueSource(strings = { "0", "7", "" })
    void samplesOnlyTheMarkerBoundedOutput(String status) {
        var screen = new TerminalScreen(new TerminalSize(16, 4), 12);
        var ranges = new CommandRanges();
        var parser = parser(screen, ranges);
        parser.accept((marker("B") + "command\r\n" + marker("C") + "output\r\n"
                + marker("D;" + status) + "prompt").getBytes(StandardCharsets.UTF_8));
        var block = ranges.snapshot().getFirst();
        assertThat(block.exitCode()).isEqualTo(status.isEmpty() ? null : Integer.valueOf(status));
        assertThat(CommandRanges.sample(screen, block.command(), block.output()).orElseThrow().plainText(true, false))
                .isEqualTo("command");
        assertThat(CommandRanges.sample(screen, block.output(), block.end()).orElseThrow().plainText(true, false))
                .isEqualTo("output");
        screen.setAlternateScreen(true);
        assertThat(CommandRanges.sample(screen, block.output(), block.end())).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "3", "130" })
    void keepsACommandThatCompletesWithoutOutput(String status) {
        var screen = new TerminalScreen(new TerminalSize(16, 4), 12);
        var ranges = new CommandRanges();
        parser(screen, ranges).accept(("$ " + marker("B") + "cd /\r\n"
                + marker("C") + marker("D;" + status) + "$ ").getBytes(StandardCharsets.UTF_8));

        var block = ranges.snapshot().getFirst();
        assertThat(block.exitCode()).isEqualTo(Integer.valueOf(status));
        assertThat(block.output()).isEqualTo(block.end());
        assertThat(CommandRanges.sample(screen, block.command(), block.output()).orElseThrow().plainText(true, false))
                .isEqualTo("cd /");
        assertThat(CommandRanges.sample(screen, block.output(), block.end())).isEmpty();
    }

    @Test
    void refusesAnUnpairedEndAndAbandonsRangeAcrossPromptOrAttempt() {
        var screen = new TerminalScreen(new TerminalSize(16, 4), 12);
        var ranges = new CommandRanges();
        var parser = parser(screen, ranges);
        parser.accept((marker("D;0") + marker("C") + "x" + marker("A") + marker("D;0") + marker("C"))
                .getBytes(StandardCharsets.UTF_8));
        ranges.reset();
        parser.accept(("y" + marker("D;0")).getBytes(StandardCharsets.UTF_8));
        assertThat(ranges.snapshot()).isEmpty();
    }

    private static TerminalParser parser(TerminalScreen screen, CommandRanges ranges) {
        return new TerminalParser(screen, TerminalParserOptions.defaults(), event -> {
            if (event.type() == TerminalSemanticEventType.SHELL_INTEGRATION_MARKER) {
                ranges.observe(event, Instant.EPOCH);
            }
        });
    }

    private static String marker(String text) {
        return "\u001b]133;" + text + "\u0007";
    }
}
