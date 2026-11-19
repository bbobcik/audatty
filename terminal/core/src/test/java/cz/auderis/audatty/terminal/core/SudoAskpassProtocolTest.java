package cz.auderis.audatty.terminal.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class SudoAskpassProtocolTest {
    @ParameterizedTest
    @ValueSource(strings = {"\007", "\033\\"})
    void forwardsFragmentedChallengeWithoutRenderingOrSemanticCapture(String terminator) {
        var signals = new ArrayList<SudoAskpassSignal>();
        var screen = new TerminalScreen(new TerminalSize(80, 4), 100);
        var parser = new TerminalParser(screen, TerminalParserOptions.defaults(), new TerminalSemanticEventListener() {
            @Override public void onTerminalSemanticEvent(TerminalSemanticEvent event) {}
            @Override public void onSudoAskpassSignal(SudoAskpassSignal signal) { signals.add(signal); }
        });
        var input = "A\033]8249;audatty-sudo;1;challenge;0123456789abcdef0123456789abcdef" + terminator + "B";
        for (byte b : input.getBytes(StandardCharsets.US_ASCII)) parser.accept(new byte[]{b});
        assertThat(signals).singleElement().satisfies(signal -> {
            assertThat(signal.kind()).isEqualTo(SudoAskpassSignal.Kind.CHALLENGE);
            assertThat(signal.token()).isEqualTo("0123456789abcdef0123456789abcdef");
        });
        assertThat(screen.lineText(0).stripTrailing()).isEqualTo("AB");
    }

    @ParameterizedTest
    @ValueSource(strings = {"audatty-sudo;2;challenge;0123456789abcdef0123456789abcdef",
            "audatty-sudo;1;challenge;not-a-token", "audatty-sudo;1;unknown;0123456789abcdef0123456789abcdef"})
    void rejectsInvalidProtocolFrames(String payload) {
        assertThat(SudoAskpassSignal.parse(payload, payload.length())).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"receipt", "finished"})
    void acceptsLifecycleEventsWithoutPrivateText(String event) {
        var payload = "audatty-sudo;1;" + event + ";0123456789abcdef0123456789abcdef";
        assertThat(SudoAskpassSignal.parse(payload, payload.length())).isNotNull();
    }

    @org.junit.jupiter.api.Test
    void decodesReadyContextButDoesNotIncludeItInDiagnosticText() {
        var payload = "audatty-sudo;1;ready;0123456789abcdef0123456789abcdef;626f62;736572766572;6964";
        var signal = SudoAskpassSignal.parse(payload, payload.length());
        assertThat(signal).isNotNull();
        assertThat(signal.user()).isEqualTo("bob");
        assertThat(signal.host()).isEqualTo("server");
        assertThat(signal.command()).isEqualTo("id");
        assertThat(signal.toString()).doesNotContain("bob", "server", "id");
    }
}
