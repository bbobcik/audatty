package cz.auderis.audatty.app;

import cz.auderis.audatty.app.session.CommandRangesFixture;
import cz.auderis.audatty.app.session.CommandRanges;
import cz.auderis.audatty.app.semantic.SessionIdentity;
import cz.auderis.audatty.ssh.SshConnectionBinding;
import cz.auderis.audatty.ssh.SshConnectionPurpose;
import cz.auderis.audatty.ssh.hostkey.HostKeyIdentity;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationResult;
import cz.auderis.audatty.ssh.hostkey.HostKeyVerificationStatus;
import cz.auderis.audatty.ssh.probe.SshProbeResult;
import cz.auderis.audatty.ssh.probe.SshProbeStatus;
import cz.auderis.audatty.terminal.core.TerminalParser;
import cz.auderis.audatty.terminal.core.TerminalParserOptions;
import cz.auderis.audatty.terminal.core.TerminalScreen;
import cz.auderis.audatty.terminal.core.TerminalSemanticEventType;
import cz.auderis.audatty.terminal.core.TerminalSize;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IncidentEvidenceTest {
    private static final Instant OBSERVED = Instant.parse("2026-01-02T03:04:05Z");

    @Test
    void includesOrderedVerifiedEndpointsWithoutTheFreeFormRouteName() throws Exception {
        var generator = java.security.KeyPairGenerator.getInstance("Ed25519");
        var key = HostKeyIdentity.fromPublicKey("target.example", 22, generator.generateKeyPair().getPublic());
        String fingerprint = key.keyDetails().fingerprint();
        var attempt = new java.util.UUID(0, 1);
        var binding = new SshConnectionBinding(attempt, SshConnectionPurpose.SHELL,
                "target.example", 22, "operator", java.net.InetSocketAddress.createUnresolved("first.example", 2200),
                HostKeyVerificationResult.accepted(key, HostKeyVerificationStatus.KNOWN_MATCH), List.of(
                new SshConnectionBinding.Hop("first.example", 2200, "bastion-user", fingerprint),
                new SshConnectionBinding.Hop("target.example", 22, "operator", fingerprint)), "private route name");
        String preview = IncidentEvidence.preview(List.of(IncidentEvidence.verifiedSshPath(binding, OBSERVED)), "", OBSERVED);
        assertThat(preview).containsSubsequence(attempt.toString(), "Hop 1 (bastion)  bastion-user@first.example, port 2200",
                        fingerprint, "Hop 2 (destination)  operator@target.example, port 22", fingerprint)
                .doesNotContain("private route name", key.encodedKey());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "password = \"synthetic credential\"",
            "tool --api-token 'synthetic credential'",
            "Authorization: Bearer synthetic credential",
            "-----BEGIN OPENSSH PRIVATE KEY-----\nsynthetic credential\n-----END OPENSSH PRIVATE KEY-----",
            "https://operator:synthetic-credential@example.test/health"
    })
    void redactsBeforePreviewAndWritesExactlyTheReviewedText(String sensitive, @TempDir Path directory) throws Exception {
        var selected = new IncidentEvidence.Item("Terminal selection", OBSERVED, "HTTP check\n" + sensitive + "\nReady");
        String preview = IncidentEvidence.preview(List.of(selected), "Investigating response time", OBSERVED);
        assertThat(preview).contains("Terminal selection", OBSERVED.toString(), "HTTP check", "[redacted]", "Ready",
                        "Investigating response time")
                .doesNotContain("synthetic credential", "synthetic-credential");
        Path file = directory.resolve("incident.txt");
        String reviewed = preview.replace("HTTP check", "[redacted]");
        IncidentEvidence.write(file, reviewed);
        assertThat(Files.readString(file)).isEqualTo(reviewed);
        assertThatThrownBy(() -> IncidentEvidence.write(file, preview)).isInstanceOf(FileAlreadyExistsException.class);
        assertThat(Files.readString(file)).isEqualTo(reviewed);
    }

    @ParameterizedTest
    @ValueSource(strings = {"profile", "host", "port", "account"})
    void probeSummariesRequireTheSameQualifiedProfileAndEndpoint(String changed) {
        var identity = new SessionIdentity("session-local", "id", "My host", "test.example", 22, "operator");
        var allowed = probe("internal/id", "test.example", 22, "operator", "liveness");
        var unrelated = probe(changed.equals("profile") ? "import/id" : "internal/id",
                changed.equals("host") ? "other.example" : "test.example", changed.equals("port") ? 2222 : 22,
                changed.equals("account") ? "service" : "operator", "unrelated");
        var scope = new IncidentEvidence.Target("internal/id", identity);
        var probes = IncidentEvidence.matchingProbes(scope, List.of(unrelated, allowed));
        assertThat(probes).containsExactly(allowed);
        assertThat(IncidentEvidence.matchingProbes(new IncidentEvidence.Target("", identity), List.of(allowed))).isEmpty();
        String preview = IncidentEvidence.preview(List.of(allowed.item()), "", OBSERVED);
        assertThat(preview).contains("liveness", "SUCCEEDED", "PT0.003S", "stdout 10 bytes")
                .doesNotContain("unrelated", "parsed-secret");
    }

    @Test
    void boundsSelectedItemsAndTextInsteadOfTruncating() {
        var item = new IncidentEvidence.Item("Output", OBSERVED, "ok");
        var batch = IntStream.range(0, IncidentEvidence.MAX_ITEMS + 1).mapToObj(_ -> item).toList();
        assertThatThrownBy(() -> IncidentEvidence.preview(batch, "", OBSERVED))
                .isInstanceOf(IllegalArgumentException.class);
        var oversized = new IncidentEvidence.Item("Output", OBSERVED, "x".repeat(IncidentEvidence.MAX_ITEM_CHARACTERS + 1));
        assertThatThrownBy(() -> IncidentEvidence.preview(List.of(oversized), "", OBSERVED))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void commandExcerptsStopAtMarkersAndEvictedRangesAreUnavailable(boolean evicted) {
        var screen = new TerminalScreen(new TerminalSize(32, 4), 2);
        var ranges = new CommandRangesFixture();
        var parser = new TerminalParser(screen, TerminalParserOptions.defaults(), event -> {
            if (event.type() == TerminalSemanticEventType.SHELL_INTEGRATION_MARKER) {
                ranges.observe(event, OBSERVED);
            }
        });
        parser.accept(("unrelated-before\r\n\u001b]133;B\u0007fixture-command\r\n\u001b]133;C\u0007fixture-output\r\n"
                + "\u001b]133;D;7\u0007unrelated-after").getBytes(StandardCharsets.UTF_8));
        if (evicted) {
            parser.accept("\r\nlater".repeat(12).getBytes(StandardCharsets.UTF_8));
        }
        var result = IncidentEvidence.command(screen, ranges.snapshot().getFirst(), 1);
        if (evicted) {
            assertThat(result).isEmpty();
        } else {
            var item = result.orElseThrow();
            assertThat(item.observedAt()).isEqualTo(OBSERVED);
            assertThat(item.source()).contains("OSC 133", "Exit 7");
            assertThat(item.content()).isEqualTo("Command\nfixture-command\nOutput\nfixture-output");
        }
    }

    private static IncidentEvidence.ProbeSummary probe(String profile, String host, int port, String account, String id) {
        return new IncidentEvidence.ProbeSummary(profile, host, port, account, OBSERVED,
                new SshProbeResult(id, SshProbeStatus.SUCCEEDED, Duration.ofMillis(3), OptionalInt.of(0),
                        10, 0, false, Map.of("field", "parsed-secret")));
    }
}
