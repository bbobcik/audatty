package cz.auderis.audatty.app.guard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GuardScriptTest {

    @ParameterizedTest
    @ValueSource(strings = {"restore-common.sh", "runner.sh", "arm.sh", "ssh-server.sh", "firewall-nftables.sh", "firewall-ufw.sh",
            "firewall-firewalld.sh"})
    void shouldSurviveEveryShellInsideSingleQuotes(String name) {
        assertThat(GuardScripts.resource(name)).doesNotContain("'", "\\", "\t", "\r");
    }

    /** These cases change /var/lib and create an account, so they need root in a disposable system. */
    @ParameterizedTest
    @EnabledOnOs(OS.LINUX)
    @ValueSource(strings = {"missed", "kept", "restore_now", "restarted", "failing", "refusals", "hostile", "cleanup", "race"})
    void shouldRunOnADisposableSystem(String name, @TempDir Path directory) throws Exception {
        assumeTrue("0".equals(run(List.of("id", "-u")).strip()), "root");
        assumeTrue(Files.exists(Path.of("/.dockerenv")), "disposable container");
        for (var script : List.of("restore-common.sh", "runner.sh", "arm.sh")) {
            Files.writeString(directory.resolve(script), GuardScripts.resource(script));
        }
        var cases = directory.resolve("guard-cases.sh");
        var kind = directory.resolve("kind-test.sh");
        Files.writeString(cases, GuardScripts.resource("guard-cases.sh"));
        Files.writeString(kind, GuardScripts.resource("kind-test.sh"));

        var output = run(List.of("sh", cases.toString(), directory.toString(), kind.toString(), name));

        assertThat(output).contains("failures=0");
    }

    private static String run(List<String> command) throws IOException, InterruptedException {
        var process = new ProcessBuilder(command).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor(2, TimeUnit.MINUTES)).isTrue();
        return output;
    }
}
