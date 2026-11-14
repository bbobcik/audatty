package cz.auderis.audatty.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SshConfigCompatibilityTest {
    @TempDir
    Path root;

    @Test
    void reviewsOrderedIncludesPatternsAndSafeConditionsWithoutRetargetingLaunch() throws Exception {
        Path config = Files.writeString(root.resolve("config"), """
                Host app-prod app-dev
                  HostName actual.example.test
                Host app-?* !app-dev
                  Include included/*.conf
                  Port 2401
                Match originalhost app-prod host actual.example.test
                  User ops
                Match exec "unexecuted synthetic command"
                  User wrong
                Host *
                  User fallback
                  Port 2200
                """);
        Path included = Files.createDirectory(root.resolve("included"));
        Files.writeString(included.resolve("b.conf"), """
                Port 2802
                IdentityFile fixture-b
                """);
        Files.writeString(included.resolve("a.conf"), """
                Port 2801
                IdentityFile fixture-a
                Host app-dev
                  User excluded
                """);

        var hosts = new SshConfigVirtualSource(config).load();
        var prod = hosts.stream().filter(host -> host.pattern().equals("app-prod")).findFirst().orElseThrow();
        var dev = hosts.stream().filter(host -> host.pattern().equals("app-dev")).findFirst().orElseThrow();
        var overlay = new VirtualServerOverlay("ssh-config", "app-prod", "Review overlay",
                InheritableTerminalPreferences.empty(), true, McpAccessPreset.READ_ONLY, null, null, List.of());
        var profile = prod.toProfile(overlay);
        var explanation = EffectiveConnectionExplainer.explain(ApplicationSettings.defaults(), List.of(), profile,
                "ssh-config", prod, true, List.of());
        assertThat(explanation.entries()).anySatisfy(value -> {
            assertThat(value.id()).isEqualTo("openssh.review.port");
            assertThat(value.value()).isEqualTo("Differs: 2801");
            assertThat(value.origin().label()).isEqualTo("Include #1 line 1");
        });
        assertThat(explanation.entries()).anySatisfy(value -> {
            assertThat(value.id()).isEqualTo("presentation.title");
            assertThat(value.value()).isEqualTo("Review overlay");
            assertThat(value.origin().layer()).isEqualTo(EffectiveConnectionExplanation.Layer.OVERLAY);
        });
        assertThat(prod.toProfile(null).id()).isEqualTo("ssh-config:app-prod");
        assertThat(prod.toProfile(null).host()).isEqualTo("actual.example.test");
        assertThat(prod.toProfile(null).port()).isEqualTo(22);
        assertThat(prod.review().orElseThrow().port().value()).isEqualTo("2801");
        assertThat(prod.review().orElseThrow().port().origin().line()).isEqualTo(1);
        assertThat(prod.review().orElseThrow().port().origin().source()).isEqualTo("Include #1");
        assertThat(prod.review().orElseThrow().user().value()).isEqualTo("ops");
        assertThat(prod.review().orElseThrow().identityFiles()).hasSize(2);
        assertThat(dev.review().orElseThrow().port().value()).isEqualTo("2200");
        assertThat(dev.review().orElseThrow().user().value()).isEqualTo("fallback");
        assertThat(prod.review().orElseThrow().toString()).doesNotContain("unexecuted synthetic command", "fixture-a");
        assertThat(explanation.toString()).doesNotContain(root.toString(), "fixture-a", "unexecuted synthetic command");
    }

    @ParameterizedTest
    @CsvSource({"host actual.example.test, true", "originalhost app-*, true", "user deploy, true",
            "!user operator, true", "host actual.example.test user other, false", "'originalhost app-*,!app-prod', false",
            "all, true"})
    void matchesSafeFirstPassConditions(String predicate, boolean matches) throws Exception {
        var config = """
                Host app-prod
                  HostName actual.example.test
                  User deploy
                Match %s
                  Port = 2442
                Host *
                  Port 2200
                """.formatted(predicate);
        var path = Files.writeString(root.resolve("config"), config);
        var host = new SshConfigVirtualSource(path).load().getFirst();
        assertThat(host.review().orElseThrow().port().value()).isEqualTo(matches ? "2442" : "2200");
    }

    @Test
    void limitsRecursiveIncludesAndHidesUnreviewedArguments() throws Exception {
        Path config = Files.writeString(root.resolve("config"), """
                Host app-prod
                  Include another.conf
                  ProxyCommand do-not-print-argument
                  HostKeyAlias do-not-print-alias
                  Port 2240
                """);
        Files.writeString(root.resolve("another.conf"), """
                Include config
                User fixture-user
                """);
        var host = new SshConfigVirtualSource(config).load().getFirst();
        var review = host.review().orElseThrow();
        assertThat(review.user().value()).isEqualTo("fixture-user");
        assertThat(review.diagnostics()).extracting(SshConfigCompatibility.Diagnostic::directive)
                .contains("include", "proxycommand", "hostkeyalias");
        assertThat(review.toString()).doesNotContain("do-not-print", root.toString(), "another.conf");
    }
}
