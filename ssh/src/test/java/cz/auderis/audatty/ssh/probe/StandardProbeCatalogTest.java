package cz.auderis.audatty.ssh.probe;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class StandardProbeCatalogTest {

    /** A vertical bar in {@code output} stands for a line break. Exit codes follow {@code systemctl is-active}. */
    @ParameterizedTest
    @CsvSource(textBlock = """
            # output,                  exit, state,    observed, positive
            active|active,             0,    active,   true,     true
            active|inactive,           0,    active,   true,     true
            inactive|active,           0,    active,   true,     true
            inactive|inactive,         3,    inactive, true,     false
            unknown|inactive,          3,    inactive, true,     false
            inactive|failed,           3,    failed,   false,    false
            activating|inactive,       3,    activating, false,  false
            inactive|inactive,         4,    inactive, false,    false
            unknown|unknown,           3,    unknown,  false,    false
            active,                    0,    ,         false,    false
            active|active|active,      0,    ,         false,    false
            active|running,            0,    ,         false,    false
            '',                        1,    ,         false,    false
            """)
    void readsTheSshServiceUnderEitherUnitName(String output, int exit, String state, boolean observed, boolean positive) {
        var probe = StandardProbeCatalog.definitions().stream()
                .filter(definition -> definition.id().equals("ssh-service")).findFirst().orElseThrow();
        String text = output.replace('|', '\n') + "\n";

        var fields = StandardProbeCatalog.parse(probe, text).orElseGet(Map::of);
        var result = SshProbeResult.completed(probe, exit, Duration.ofMillis(1), text.length(), 0, fields);

        assertThat(fields).isEqualTo(state == null ? Map.of() : Map.of("state", state));
        assertThat(StandardProbeCatalog.observed(probe.id(), result.status().name(), exit, text.length(), 0, fields))
                .isEqualTo(observed);
        assertThat(StandardProbeCatalog.hasPositiveEvidence(probe, result, "operator")).isEqualTo(positive);
    }
}
