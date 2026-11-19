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
    void canonicalReviewHasStableBytesAndRoundTrips() {
        var manifest = new Manifest(List.of(new ManifestRecord(RecordKind.CONTEXT, "target",
                new TreeMap<>(Map.of("home", "/home/café", "account", "demo")))));
        assertThat(new String(SnippetInstallManifest.canonicalBytes(manifest), StandardCharsets.UTF_8)).isEqualTo(
                "audatty-plan;2\ncontext;target;account;64656d6f\ncontext;target;home;2f686f6d652f636166c3a9\n");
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
