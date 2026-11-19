package cz.auderis.audatty.app.snippets;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SnippetEnvTest {
    @TempDir Path root;

    @Test
    void loadsOnlyTheFirstDotenv() throws Exception {
        var directory = Files.createDirectories(root.resolve("snippets/bash"));
        var source = directory.resolve("sample.sh");
        Files.writeString(root.resolve(".env"), "LABEL=far\n");
        assertThat(SnippetEnv.load(root, source)).containsEntry("LABEL", "far");
        var nearest = directory.resolve(".env");
        Files.writeString(nearest, "  # empty\n");
        assertThat(SnippetEnv.load(root, source)).isEmpty();
        Files.writeString(nearest, "LABEL=valid\nsecret without equals\n");
        assertThatThrownBy(() -> SnippetEnv.load(root, source)).isInstanceOf(SnippetFailure.class)
                .hasMessageContaining(".env:2").hasMessageNotContaining("secret without equals");
    }

    @Test
    void boundsSearchByRootAndFiveParents() throws Exception {
        var source = Files.createDirectories(root.resolve("a/b/c/d/e/f")).resolve("sample.sh");
        Files.writeString(root.resolve(".env"), "KEY=sixth\n");
        assertThat(SnippetEnv.load(root, source)).isEmpty();
        Files.writeString(root.resolve("a/.env"), " KEY = ' fifth # = ' \n");
        assertThat(SnippetEnv.load(root, source)).containsEntry("KEY", " fifth # = ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GOOD=duplicate", "audatty_host=private", "export BAD=private", "BAD='private", "BAD=x\rsecret"})
    void rejectsInvalidSecondLineAsAWhole(String invalid) throws Exception {
        var directory = Files.createDirectories(root.resolve("snippets/zsh"));
        Files.writeString(root.resolve(".env"), "GOOD=far\n");
        Files.writeString(directory.resolve(".env"), "GOOD=near\r\n" + invalid + "\n");
        assertThatThrownBy(() -> SnippetEnv.load(root, directory.resolve("sample.zsh")))
                .isInstanceOf(SnippetFailure.class).hasMessageContaining(".env:2").hasMessageNotContaining(invalid);
    }
}
