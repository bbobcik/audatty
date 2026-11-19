package cz.auderis.audatty.terminal.core;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

import static org.assertj.core.api.Assertions.assertThat;

class ShellTimeoutProtocolTest {
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "audatty-timeout;1;prompt;42;%7;shell-1;1;300;900;default|true",
            "audatty-timeout;1;ready;-;-;shell-1;1|true",
            "audatty-timeout;2;prompt;-;-;shell-1;1;300;hold|true",
            "audatty-timeout;2;prompt;-;-;shell-1;1;300;-|true",
            "audatty-timeout;2;ready;-;-;shell-1;1|true",
            "audatty-timeout;2;started;-;-;shell-1;1;999999999|true",
            "audatty-timeout;2;started;-;-;shell-1;1;9223372036854775807|true",
            "audatty-timeout;2;started;-;-;shell-1;1;9223372036854775808|false",
            "audatty-timeout;2;started;-;-;shell-1;1;0|false",
            "audatty-timeout;1;ready;42;-;shell-1;1|false",
            "audatty-timeout;1;prompt;-;-;shell-1;1;-3;900;default|false",
            "audatty-timeout;1;prompt;-;-;shell-1;1;300;900;invalid name|false"
    })
    void emitsOnlyRecognizedBoundedReports(String payload, boolean expected) {
        var events = new ArrayList<TerminalSemanticEvent>();
        var parser = new TerminalParser(new TerminalScreen(new TerminalSize(20, 4), 100),
                TerminalParserOptions.defaults(), events::add);
        parser.accept(("\u001b]8247;" + payload.substring(0, 10)).getBytes(StandardCharsets.US_ASCII));
        parser.accept((payload.substring(10) + "\u0007").getBytes(StandardCharsets.US_ASCII));
        assertThat(events.stream().anyMatch(event -> event.type().name().equals("SHELL_TIMEOUT"))).isEqualTo(expected);
    }
}
