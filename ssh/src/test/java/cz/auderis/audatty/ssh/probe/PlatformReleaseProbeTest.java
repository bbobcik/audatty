package cz.auderis.audatty.ssh.probe;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformReleaseProbeTest {
    private static final SshProbeDefinition PROBE = StandardProbeCatalog.definitions().stream()
            .filter(definition -> definition.id().equals("platform-release")).findFirst().orElseThrow();

    /** A vertical bar stands for a line break, {@code <n>} for n letters and {@code <CR>} and {@code <BEL>} for those characters. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', quoteCharacter = '`', textBlock = """
            ID="rocky"|VERSION_ID="9.4";                                                   rocky 9.4
            ID=arch;                                                                       arch
            ID=arch|VERSION_ID="";                                                         arch
            ID=alpine|VERSION_ID=3.20.3;                                                   alpine 3.20.3
            NAME="Debian GNU/Linux"|ID='debian'|VERSION_ID='12'|HOME_URL="https://a.test/"; debian 12
            ID=debian|VERSION_ID=11|ID=ubuntu|VERSION_ID=24.04;                            ubuntu 24.04
            ID=arch<CR>|BUILD_ID=rolling<CR>;                                            arch
            ID=<64>;                                                                       <64>
            VERSION_ID=1|ID_LIKE=debian;
            ID=;
            ID="open suse";
            ID="arch;
            ID=Arch;
            ID=$(reboot);
            ID=arch|VERSION_ID=$(id);
            ID=arch|VERSION_ID="1 2";
            ID=deb<BEL>ian;
            ID=<65>;
            ID=arch|VERSION_ID=<65>;
            ID=arch|#<2048>;
            ``;
            """)
    void keepsOnlyTheReleaseOfTheDistribution(String output, String release) {
        byte[] bytes = expand(output.replace('|', '\n') + "\n")
                .getBytes(StandardCharsets.UTF_8);
        var stream = new ApacheMinaSshProbeExecutor.CountingOutput(2048);
        stream.write(bytes, 0, bytes.length);

        var fields = stream.parse(PROBE).orElseGet(Map::of);

        assertThat(fields).isEqualTo(release == null ? Map.of() : Map.of("release", expand(release)));
    }

    @ParameterizedTest
    @CsvSource({"ID=arch, 0, true", "'', 1, false"})
    void observesAReleaseOnlyWhenTheFileWasRead(String output, int exit, boolean observed) {
        var fields = StandardProbeCatalog.parse(PROBE, output).orElseGet(Map::of);
        var result = SshProbeResult.completed(PROBE, exit, Duration.ofMillis(1), output.length(), 0, fields);

        assertThat(PROBE.command()).isEqualTo("cat /etc/os-release");
        assertThat(StandardProbeCatalog.observed(PROBE.id(), result.status().name(), exit, output.length(), 0, fields))
                .isEqualTo(observed);
        assertThat(StandardProbeCatalog.hasPositiveEvidence(PROBE, result, "operator")).isEqualTo(observed);
    }

    private static String expand(String text) {
        return text.replace("<CR>", "\r").replace("<BEL>", "\7").replace("<2048>", "x".repeat(2048)).replace("<64>", "a".repeat(64)).replace("<65>", "a".repeat(65));
    }
}
