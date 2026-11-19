package cz.auderis.audatty.app.snippets;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SnippetInstallBundleTest {
    private static final UUID RUN = UUID.fromString("12345678-1234-1234-1234-123456789abc");

    @ParameterizedTest
    @ValueSource(strings = {"# René's café\n", "# no final newline", "# @@{literal}@@\n"})
    void offersTheSamePinnedBytesInBothLaunchers(String body) throws Exception {
        var bundle = SnippetInstallBundle.prepare(RUN, List.of(file(body)));
        assertThat(bundle.script()).startsWith("#!/bin/sh\n").contains("12345678123412341234123456789abc");
        assertThat(bundle.command()).doesNotContain("\n", "\r", body)
                .contains(Base64.getEncoder().encodeToString(bundle.script().getBytes(StandardCharsets.UTF_8)));
        assertThat(bundle.toString()).doesNotContain("café", "base64", "#!");
    }

    @Test
    void rejectsAnEmptyOrRepeatedSelection() {
        var item = file("private");
        assertThatThrownBy(() -> SnippetInstallBundle.prepare(RUN, List.of())).isInstanceOf(SnippetFailure.class);
        assertThatThrownBy(() -> SnippetInstallBundle.prepare(RUN, List.of(item, item))).isInstanceOf(SnippetFailure.class);
    }

    private static RenderedInstallItem file(String body) {
        var spec = new SnippetInstallSpec(SnippetInstallSpec.Kind.FILE, Optional.of("~/Report's file"));
        return new RenderedInstallItem(new SnippetLibrary.Key(SnippetShell.GENERIC, "report"), spec,
                SnippetLibrary.Source.LOCAL, body, spec.suggestedPath());
    }
}
