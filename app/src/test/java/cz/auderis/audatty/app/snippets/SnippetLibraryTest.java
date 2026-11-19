package cz.auderis.audatty.app.snippets;

import java.nio.file.Files;
import java.nio.file.Path;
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
        var file = library.export(key).localFile();
        assertThat(Files.readString(file)).contains("#~# audatty-snippet: public-key");
        var helper = file.resolveSibling("public-key.d/public-key.sh");
        assertThat(Files.readString(helper)).contains("@@PUBLIC_KEY@@");
        Files.writeString(helper, "# Local helper\n");
        assertThat(library.export(key).skipped()).contains(helper, file);
        assertThat(library.load(key).assets()).containsEntry("public-key.sh", "# Local helper\n");
    }

    @Test
    void leavesMainAbsentWhenTheExistingHelperIsUnusable() throws Exception {
        var library = new SnippetLibrary(profile);
        var key = new SnippetLibrary.Key(SnippetShell.FISH, "public-key");
        Files.createDirectories(profile.resolve("snippets/fish/public-key.d/public-key.sh"));
        assertThatThrownBy(() -> library.export(key)).isInstanceOf(SnippetFailure.class).hasMessageContaining("public-key.sh");
        assertThat(profile.resolve("snippets/fish/public-key.fish")).doesNotExist();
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
            var first = pool.submit(() -> { start.await(); return library.export(key); });
            var second = pool.submit(() -> { start.await(); return library.export(key); });
            start.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS).skipped()).contains(local);
            assertThat(second.get(5, TimeUnit.SECONDS).skipped()).contains(local);
            assertThat(Files.readAllBytes(local)).isEqualTo(original);
            assertThat(library.load(key).assets().get("public-key.sh")).contains("@@PUBLIC_KEY@@");
        }
    }
}
