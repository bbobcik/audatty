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
    @ValueSource(booleans = {false, true})
    void onlyACompleteMatchingReviewEnablesApproval(boolean wrongDigest) {
        var review = new StagedSnippetInstallReview(key, Phase.INSPECT, Clock.fixed(now, ZoneOffset.UTC));
        var fields = new TreeMap<>(Map.of("account", "demo", "host", "host", "home", "/home/demo", "shell", "bash",
                "fingerprint", "fp", "cwd", "/home/demo", "startup-root", "/home/demo"));
        var manifest = new Manifest(List.of(new ManifestRecord(RecordKind.CONTEXT, "target", fields),
                new ManifestRecord(RecordKind.EFFECT, "one", new TreeMap<>(Map.of("id", "one", "path", "/home/demo/file", "action", "create", "summary", "Fixture"))),
                new ManifestRecord(RecordKind.DEADLINE, "window", new TreeMap<>(Map.of("expires", "1600")))));
        byte[] bytes = SnippetInstallManifest.canonicalBytes(manifest);
        review.accept(signal(1, new SnippetInstallSignal.Context("demo", "host", "/home/demo", "bash", "fp", "/home/demo", "/home/demo")));
        review.accept(new SnippetInstallSignal(key.token(), 2, 2, 1,
                new SnippetInstallSignal.Effect("one", "create", "/home/demo/file", "Fixture"), 2, "inspect"));
        review.accept(signal(3, new SnippetInstallSignal.ManifestChunk(0, HexFormat.of().formatHex(bytes))));
        review.accept(signal(4, new SnippetInstallSignal.InspectionEnd(3, 1, bytes.length, 1600,
                wrongDigest ? "a".repeat(64) : SnippetInstallManifest.sha256(manifest))));
        assertThat(review.snapshot().state()).isEqualTo(wrongDigest ? StagedSnippetInstallReview.State.FAILED : StagedSnippetInstallReview.State.REVIEWED);
        if (!wrongDigest) {
            review.tick(now.plusSeconds(600));
            assertThat(review.snapshot().state()).isEqualTo(StagedSnippetInstallReview.State.EXPIRED);
            assertThat(review.snapshot().plan()).isNull();
        }
    }
}
