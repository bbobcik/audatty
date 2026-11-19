package cz.auderis.audatty.app.snippets;

import cz.auderis.audatty.terminal.core.SnippetInstallSignal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.time.*;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.HexFormat;
import static cz.auderis.audatty.app.snippets.SnippetInstallPlan.*;
import static org.assertj.core.api.Assertions.*;

class StagedSnippetInstallReviewTest {
    @ParameterizedTest @ValueSource(booleans = {false, true})
    void applyRetainsApprovedPathsAndRequiresEveryResult(boolean partialFailure) {
        var manifest = new Manifest(List.of(
                new ManifestRecord(RecordKind.INPUT, "i1", new TreeMap<>(Map.of("source", "a".repeat(64)))),
                new ManifestRecord(RecordKind.EFFECT, "e1", new TreeMap<>(Map.of("id", "backup", "item", "1", "path", "/backup", "action", "create", "summary", "Backup"))),
                new ManifestRecord(RecordKind.EFFECT, "e2", new TreeMap<>(Map.of("id", "relocate", "item", "1", "path", "/destination", "action", "create", "summary", "Relocate")))));
        var context = new Context("demo", "host", "/home/demo", "bash", "f".repeat(64), "/home/demo", "/home/demo");
        var approved = new SnippetInstallPlan(key, context, now.plusSeconds(600), manifest, "a".repeat(64));
        var review = new StagedSnippetInstallReview(key, Phase.APPLY, Clock.fixed(now, ZoneOffset.UTC), approved);
        review.accept(new SnippetInstallSignal(key.token(), 2, 1, 0, new SnippetInstallSignal.Context("demo", "host", "/home/demo", "bash", "f".repeat(64), "/home/demo", "/home/demo"), 2, "apply"));
        if (partialFailure) review.accept(new SnippetInstallSignal(key.token(), 2, 2, 1, new SnippetInstallSignal.EffectResult("backup", "installed"), 2, "apply"));
        review.accept(new SnippetInstallSignal(key.token(), 2, partialFailure ? 3 : 2, 0, partialFailure ? new SnippetInstallSignal.Failure("io") : SnippetInstallSignal.Boundary.END, 2, "apply"));
        assertThat(review.snapshot().state()).isEqualTo(StagedSnippetInstallReview.State.FAILED);
        assertThat(review.snapshot().outcomes()).anyMatch(s -> s.contains("/destination") && s.contains("unconfirmed"));
        if (partialFailure) assertThat(review.snapshot().outcomes()).anyMatch(s -> s.contains("/backup") && s.contains("installed"));
    }
    private final Key key = new Key(UUID.fromString("12345678-1234-1234-1234-123456789abc"), 2);
    private final Instant now = Instant.ofEpochSecond(1000);

    @Test
    void rejectsRecord2049BeforeRetainingIt() {
        var review = new StagedSnippetInstallReview(key, Phase.INSPECT, Clock.fixed(now, ZoneOffset.UTC));
        for (int i = 0; i < 2049; i++) review.accept(signal(i + 1, new SnippetInstallSignal.ManifestChunk(i, "61")));
        assertThat(review.snapshot().issue().reason()).isEqualTo("SNIPPET_INSTALL_LIMIT");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    void rejectsUnorderedCurrentPhase(int sequence) {
        var review = new StagedSnippetInstallReview(key, Phase.INSPECT, Clock.fixed(now, ZoneOffset.UTC));
        review.accept(signal(sequence, new SnippetInstallSignal.ManifestChunk(0, "61")));
        assertThat(review.snapshot().issue().reason()).isEqualTo("SNIPPET_INSTALL_INVALID_REPORT");
    }

    @Test
    void warningAppliesOnlyWhileAwaitingReportsAndInvalidationDisablesReview() {
        var review = new StagedSnippetInstallReview(key, Phase.DISCOVERY, Clock.fixed(now, ZoneOffset.UTC));
        review.tick(now.plusSeconds(60));
        assertThat(review.snapshot().warning()).isTrue();
        review.accept(new SnippetInstallSignal(key.token(), 2, 1, 0,
                new SnippetInstallSignal.Context("demo", "host", "/home/demo", "bash", "fp", "/home/demo", "/home/demo"), 2, "discovery"));
        assertThat(review.snapshot().warning()).isFalse();
        review.invalidate();
        assertThat(review.snapshot().state()).isEqualTo(StagedSnippetInstallReview.State.INVALIDATED);
    }

    private SnippetInstallSignal signal(int sequence, SnippetInstallSignal.Detail detail) {
        return new SnippetInstallSignal(key.token(), 2, sequence, 0, detail, 2, "inspect");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"false,false,false", "true,false,false", "false,true,false", "false,false,true"})
    void onlyACompleteMatchingReviewEnablesApproval(boolean wrongDigest, boolean wrongInput, boolean wrongItem) {
        var spec = new SnippetInstallSpec(SnippetInstallSpec.Kind.FILE, java.util.Optional.of("~/file"));
        var request = new SnippetInstallRequest(List.of(new RenderedInstallItem(new SnippetLibrary.Key(SnippetShell.BASH, "fixture"), spec,
                SnippetLibrary.Source.LOCAL, "fixture", spec.suggestedPath())));
        var review = new StagedSnippetInstallReview(key, Clock.fixed(now, ZoneOffset.UTC), request);
        var fields = new TreeMap<>(Map.of("account", "demo", "host", "host", "home", "/home/demo", "shell", "bash",
                "fingerprint", "f".repeat(64), "cwd", "/home/demo", "startup-root", "/home/demo"));
        var manifest = new Manifest(List.of(new ManifestRecord(RecordKind.CONTEXT, "target", fields),
                new ManifestRecord(RecordKind.INPUT, "i1", new TreeMap<>(Map.of("source", wrongInput ? "a".repeat(64) : SnippetInstallManifest.digest("fixture".getBytes(java.nio.charset.StandardCharsets.UTF_8))))),
                new ManifestRecord(RecordKind.EFFECT, "one", new TreeMap<>(Map.of("item", wrongItem ? "2" : "1", "id", "one", "path", "/home/demo/file", "action", "create", "summary", "Fixture"))),
                new ManifestRecord(RecordKind.DEADLINE, "window", new TreeMap<>(Map.of("expires", "1600")))));
        byte[] bytes = SnippetInstallManifest.canonicalBytes(manifest);
        review.accept(signal(1, new SnippetInstallSignal.Context("demo", "host", "/home/demo", "bash", "f".repeat(64), "/home/demo", "/home/demo")));
        review.accept(new SnippetInstallSignal(key.token(), 2, 2, 1,
                new SnippetInstallSignal.Effect("one", "create", "/home/demo/file", "Fixture"), 2, "inspect"));
        review.accept(signal(3, new SnippetInstallSignal.ManifestChunk(0, HexFormat.of().formatHex(bytes))));
        review.accept(signal(4, new SnippetInstallSignal.InspectionEnd(3, 1, bytes.length, 1600,
                wrongDigest ? "a".repeat(64) : SnippetInstallManifest.sha256(manifest))));
        boolean invalid = wrongDigest || wrongInput || wrongItem;
        assertThat(review.snapshot().state()).isEqualTo(invalid ? StagedSnippetInstallReview.State.FAILED : StagedSnippetInstallReview.State.REVIEWED);
        if (!invalid) {
            review.tick(now.plusSeconds(600));
            assertThat(review.snapshot().state()).isEqualTo(StagedSnippetInstallReview.State.EXPIRED);
            assertThat(review.snapshot().plan()).isNull();
        }
    }
}
