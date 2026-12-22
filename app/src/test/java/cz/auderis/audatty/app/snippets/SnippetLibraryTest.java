package cz.auderis.audatty.app.snippets;

import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SnippetLibraryTest {
    @TempDir Path profile;

    @Test
    void keepsPreambleAndBodyWithCrLf() throws Exception {
        var key = new SnippetLibrary.Key(SnippetShell.BASH, "color-prompt");
        var library = new SnippetLibrary(profile);
        var file = profile.resolve("snippets/bash/color-prompt.sh");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "#!bash\r\n\r\n# Keep me\r\n#~# audatty-snippet: color-prompt\r\n"
                + "#~# name: Local color\r\n#~# description: Local description\r\necho purple\r\n#~# ordinary\r\n");
        assertThat(library.load(key).body()).isEqualTo("#!bash\n\n# Keep me\necho purple\n#~# ordinary\n");
        assertThat(library.load(new SnippetLibrary.Key(SnippetShell.ZSH, "color-prompt")).localFile()).isNull();
        Files.writeString(file, "#~# audatty-snippet: wrong\n");
        assertThatThrownBy(() -> library.load(key)).isInstanceOf(SnippetFailure.class);
        assertThat(library.list(SnippetShell.BASH)).anyMatch(entry -> entry.key().equals(key) && entry.issue() != null);
        Files.delete(file);
        assertThat(library.load(key).localFile()).isNull();
    }

    @Test
    void exportsTemplateAndHelpersWithoutClobbering() throws Exception {
        var key = new SnippetLibrary.Key(SnippetShell.FISH, "public-key");
        var library = new SnippetLibrary(profile);
        var result = library.exportBuiltIns();
        var file = profile.resolve("snippets/fish/public-key.fish");
        assertThat(result.copied()).hasSize(32).contains(file, profile.resolve("snippets/bash/timeout.sh"),
                profile.resolve("snippets/generic/service-restart.sh"),
                profile.resolve("snippets/generic/readline-editing.sh"),
                profile.resolve("snippets/generic/tmux-session-defaults.d/managed-config.sh"),
                profile.resolve("snippets/zsh/shell-integration.d/integration-cwd.sh"),
                profile.resolve("snippets/bash/tmux-timeout.d/tmux-timeout.py"));
        assertThat(result.skipped()).isEmpty();
        assertThat(result.failures()).isEmpty();
        assertThat(Files.readString(file)).contains("#~# audatty-snippet: public-key");
        var helper = file.resolveSibling("public-key.d/public-key.sh");
        assertThat(Files.readString(helper)).contains("@@PUBLIC_KEY@@");
        Files.writeString(helper, "# Local helper\n");
        var repeated = library.exportBuiltIns();
        assertThat(repeated.skipped()).containsExactlyElementsOf(result.copied());
        assertThat(repeated.copied()).isEmpty();
        assertThat(repeated.failures()).isEmpty();
        assertThat(library.load(key).assets()).containsEntry("public-key.sh", "# Local helper\n");
    }

    @Test
    void skipsExistingDestinationsAndContinuesPastABlockedSubdirectory() throws Exception {
        var fish = Files.createDirectories(profile.resolve("snippets/fish"));
        var malformedOverride = fish.resolve("color-prompt.fish");
        byte[] original = {(byte) 0xff, (byte) 0xfe, 0};
        Files.write(malformedOverride, original);
        var blockedDirectory = Files.writeString(fish.resolve("public-key.d"), "operator file");
        var existingHelper = Files.createDirectories(fish.resolve("sudo-askpass.d/sudo-body.sh"));

        var result = new SnippetLibrary(profile).exportBuiltIns();

        assertThat(result.skipped()).contains(malformedOverride, existingHelper);
        assertThat(result.failures()).singleElement().satisfies(issue ->
                assertThat(issue.getMessage()).contains("public-key.d"));
        assertThat(Files.readAllBytes(malformedOverride)).isEqualTo(original);
        assertThat(Files.readString(blockedDirectory)).isEqualTo("operator file");
        assertThat(existingHelper).isDirectory();
        assertThat(fish.resolve("public-key.fish")).doesNotExist();
        assertThat(fish.resolve("sudo-askpass.fish")).isRegularFile();
        assertThat(profile.resolve("snippets/zsh/public-key.zsh")).isRegularFile();
    }

    @Test
    void replacesBundledTemplatesAndHelpersWithoutTouchingOtherFiles() throws Exception {
        var fish = Files.createDirectories(profile.resolve("snippets/fish/public-key.d"));
        var template = Files.writeString(fish.resolveSibling("public-key.fish"), "# Local template\n");
        var helper = Files.writeString(fish.resolve("public-key.sh"), "# Local helper\n");
        var extra = Files.writeString(fish.resolve("my-helper.sh"), "# Extra helper\n");
        var custom = Files.writeString(fish.resolveSibling("my-snippet.fish"), "# Custom snippet\n");
        var directory = Files.createDirectory(fish.resolveSibling("color-prompt.fish"));

        var result = new SnippetLibrary(profile).exportBuiltIns(SnippetLibrary.ExistingFiles.REPLACE);

        assertThat(result.replaced()).containsExactlyInAnyOrder(template, helper);
        assertThat(result.copied()).hasSize(29);
        assertThat(result.failures()).singleElement().satisfies(failure ->
                assertThat(failure.getMessage()).contains("color-prompt.fish"));
        assertThat(template).content().contains("#~# audatty-snippet: public-key");
        assertThat(helper).content().contains("@@PUBLIC_KEY@@");
        assertThat(extra).hasContent("# Extra helper");
        assertThat(custom).hasContent("# Custom snippet");
        assertThat(directory).isDirectory();
    }

    @Test
    void exportsOnAFileSystemWithoutHardLinks() throws Exception {
        try (var archive = FileSystems.newFileSystem(profile.resolve("profile.zip"), Map.of("create", "true"))) {
            var archiveProfile = Files.createDirectory(archive.getPath("/profile"));
            var library = new SnippetLibrary(archiveProfile);
            var result = library.exportBuiltIns();
            assertThat(result.copied()).hasSize(32);
            assertThat(result.failures()).isEmpty();
            var timeout = archiveProfile.resolve("snippets/bash/timeout.sh");
            assertThatThrownBy(() -> Files.createLink(archiveProfile.resolve("link"), timeout))
                    .isInstanceOf(UnsupportedOperationException.class);
            var bundledTimeout = Files.readString(timeout);
            assertThat(bundledTimeout).contains("#~# audatty-snippet: timeout");
            Files.writeString(timeout, "# Local timeout\n");
            var replaced = library.exportBuiltIns(SnippetLibrary.ExistingFiles.REPLACE);
            assertThat(replaced.failures()).isEmpty();
            assertThat(replaced.replaced()).hasSize(32);
            assertThat(Files.readString(timeout)).isEqualTo(bundledTimeout);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"#~# name: Duplicate\n", "#~# version: 2\n", "#~# template-type: unknown\n"})
    void keepsOtherEntriesAvailableBesideAnInvalidHeader(String extra) throws Exception {
        var directory = Files.createDirectories(profile.resolve("snippets/bash"));
        Files.writeString(directory.resolve("invalid.sh"), """
                #~# audatty-snippet: invalid
                #~# name: Unicode entrée
                #~# description: Malformed fixture.
                """ + extra + "printf invalid\n");
        var entries = new SnippetLibrary(profile).list(SnippetShell.BASH);
        assertThat(entries).anyMatch(entry -> entry.key().id().equals("invalid") && entry.issue() != null)
                .anyMatch(entry -> entry.key().id().equals("shell-integration") && entry.issue() == null);
    }

    @Test
    void concurrentExportsPreserveAnExistingLocalTemplate() throws Exception {
        var library = new SnippetLibrary(profile);
        var key = new SnippetLibrary.Key(SnippetShell.FISH, "public-key");
        var local = Files.createDirectories(profile.resolve("snippets/fish")).resolve("public-key.fish");
        Files.writeString(local, """
                #~# audatty-snippet: public-key
                #~# name: Custom key installer
                #~# description: Demo override.
                #~# template-type: public-key
                command sh -c @@INSTALLER@@
                """);
        var original = Files.readAllBytes(local);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var start = new CountDownLatch(1);
            var first = pool.submit(() -> { start.await(); return library.exportBuiltIns(); });
            var second = pool.submit(() -> { start.await(); return new SnippetLibrary(profile).exportBuiltIns(); });
            start.countDown();
            var firstResult = first.get(5, TimeUnit.SECONDS);
            var secondResult = second.get(5, TimeUnit.SECONDS);
            assertThat(firstResult.skipped()).contains(local);
            assertThat(secondResult.skipped()).contains(local);
            assertThat(firstResult.failures()).isEmpty();
            assertThat(secondResult.failures()).isEmpty();
            assertThat(firstResult.copied()).doesNotContainAnyElementsOf(secondResult.copied());
            assertThat(firstResult.copied().size() + secondResult.copied().size()).isEqualTo(31);
            assertThat(Files.readAllBytes(local)).isEqualTo(original);
            assertThat(library.load(key).assets().get("public-key.sh")).contains("@@PUBLIC_KEY@@");
        }
    }
}
