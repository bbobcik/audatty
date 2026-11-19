package cz.auderis.audatty.terminal.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class SnippetInstallProtocolTest {
    private static final String PREFIX = "audatty-install;1;1234567890abcdef1234567890abcdef;1;1;";

    @ParameterizedTest
    @ValueSource(strings = {"manifest-chunk;0;6162", "inspection-end;1;1;2;1234567890;aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
    void acceptsStagedInspectionReports(String payload) {
        var signal = SnippetInstallSignal.parse("audatty-install;2;1234567890abcdef1234567890abcdef;2;inspect;1;0;" + payload, 200);
        assertThat(signal).isNotNull();
        assertThat(signal.version()).isEqualTo(2);
        assertThat(signal.phase()).isEqualTo("inspect");
    }

    @ParameterizedTest
    @ValueSource(strings = {"\007", "\033\\"})
    void decodesFragmentedReportsOnlyOnPrivateListener(String end) {
        var reports = new ArrayList<SnippetInstallSignal>();
        var events = new ArrayList<TerminalSemanticEvent>();
        var screen = new TerminalScreen(new TerminalSize(80, 4), 100);
        var parser = new TerminalParser(screen, TerminalParserOptions.defaults(), new TerminalSemanticEventListener() {
            @Override public void onTerminalSemanticEvent(TerminalSemanticEvent event) { events.add(event); }
            @Override public void onSnippetInstallSignal(SnippetInstallSignal signal) { reports.add(signal); }
        });
        var input = "A\033]8248;" + PREFIX + "1;effect;block;replace;2f746d702fc3a9;70726976617465" + end
                + "\033]8247;audatty-timeout;1;ready;-;-;shell-1;1" + end + "B";
        for (var b : input.getBytes(StandardCharsets.US_ASCII)) parser.accept(new byte[]{b});
        assertThat(reports).singleElement().satisfies(signal -> {
            assertThat(signal.detail()).isEqualTo(new SnippetInstallSignal.Effect("block", "replace", "/tmp/é", "private"));
            assertThat(signal.toString()).doesNotContain("private", "/tmp");
        });
        assertThat(screen.lineText(0).stripTrailing()).isEqualTo("AB");
        assertThat(events).extracting(TerminalSemanticEvent::type).containsExactly(TerminalSemanticEventType.SHELL_TIMEOUT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0;inspected", "0;ready;737663;686f7374;2f686f6d65;62617368", "0;cancelled",
            "0;end", "0;applying", "2;result;installed", "1;failure;target_changed"})
    void acceptsTypedObservations(String payload) {
        assertThat(SnippetInstallSignal.parse(PREFIX + payload, 120)).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0;apply", "0;effect;x;create;2f61;62", "1;result;run",
            "1;effect;x;create;2f610a;62", "1;effect;x;create;2f80;62", "1;failure;private secret",
            "1;effect;x;create;2f;1", "0;inspected;surplus", "99999999999;cancelled"})
    void rejectsMalformedOrActionableFrames(String payload) {
        assertThat(SnippetInstallSignal.parse(PREFIX + payload, 120)).isNull();
        assertThat(SnippetInstallSignal.parse(PREFIX.replace("install;1;", "install;2;") + "0;end", 120)).isNull();
        assertThat(SnippetInstallSignal.parse(PREFIX + "0;end", 8193)).isNull();
    }
}
