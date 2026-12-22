package cz.auderis.audatty.app.gui.editor;

import cz.auderis.audatty.app.snippets.SnippetLibrary;
import cz.auderis.audatty.app.snippets.SnippetShell;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Keeps the snippet references in help complete. */
class SnippetHelpTest {
    private static final Path HELP = Path.of("src/main/help/en");

    @ParameterizedTest
    @EnumSource(SnippetShell.class)
    void describesEveryBuiltInSnippet(SnippetShell shell, @TempDir Path profile) throws IOException {
        String help = Files.readString(HELP.resolve("ref.snippets.md"));

        assertThat(new SnippetLibrary(profile).list(shell)).isNotEmpty()
                .allSatisfy(entry -> assertThat(help).contains("## " + entry.name()));
    }

    @Test
    void listsEveryBuiltInVariable() throws IOException {
        String help = Files.readString(HELP.resolve("ref.snippet-variables.md"));

        assertThat(ServerSnippets.BUILT_INS)
                .allSatisfy(name -> assertThat(help).contains("| `" + name + "` |"));
    }
}
