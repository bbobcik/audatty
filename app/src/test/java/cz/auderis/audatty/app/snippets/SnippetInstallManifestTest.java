package cz.auderis.audatty.app.snippets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import static cz.auderis.audatty.app.snippets.SnippetInstallPlan.*;
import static org.assertj.core.api.Assertions.*;

class SnippetInstallManifestTest {
    @Test
    void rejectsLogicalRecordOverflowInsideOneChunkAndUnknownSchema() {
        var raw = new StringBuilder("audatty-plan;2\n");
        for (int i = 0; i < 2049; i++) raw.append("baseline;b").append(i).append(";type;66696c65\n");
        assertThatThrownBy(() -> SnippetInstallManifest.parse(raw.toString().getBytes(StandardCharsets.UTF_8))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> SnippetInstallManifest.parse("audatty-plan;2\ninput;i1;unknown;61\n".getBytes(StandardCharsets.UTF_8))).isInstanceOf(IllegalArgumentException.class);
    }
    @Test
    void canonicalReviewHasStableBytesAndRoundTrips() {
        var manifest = new Manifest(List.of(new ManifestRecord(RecordKind.BASELINE, "target",
                new TreeMap<>(Map.of("path", "/home/café", "type", "file")))));
        assertThat(new String(SnippetInstallManifest.canonicalBytes(manifest), StandardCharsets.UTF_8)).isEqualTo(
                "audatty-plan;2\nbaseline;target;path;2f686f6d652f636166c3a9\nbaseline;target;type;66696c65\n");
        assertThat(SnippetInstallManifest.parse(SnippetInstallManifest.canonicalBytes(manifest))).isEqualTo(manifest);
        assertThat(manifest.toString()).doesNotContain("café", "demo");
    }

    @ParameterizedTest
    @ValueSource(strings = {"digest", "owner", "mode", "parent", "alias", "exists", "type"})
    void bindsEveryRevalidationInput(String field) {
        var original = new Manifest(List.of(new ManifestRecord(RecordKind.BASELINE, "file", new TreeMap<>(Map.of(field, "old")))));
        var changed = new Manifest(List.of(new ManifestRecord(RecordKind.BASELINE, "file", new TreeMap<>(Map.of(field, "new")))));
        assertThat(SnippetInstallManifest.sha256(original)).isNotEqualTo(SnippetInstallManifest.sha256(changed));
    }

    @ParameterizedTest
    @ValueSource(strings = {"audatty-plan;2\ncontext;target;account;ff\n", "audatty-plan;2\ncontext;target;account;61\ncontext;target;account;62\n"})
    void rejectsInvalidOrDuplicateFields(String raw) {
        assertThatThrownBy(() -> SnippetInstallManifest.parse(raw.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
