package cz.auderis.audatty.app.gui.editor;

import cz.auderis.audatty.app.snippets.SnippetLibrary;
import cz.auderis.audatty.app.snippets.SnippetShell;
import cz.auderis.audatty.settings.ShellTimeoutSettings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class GenericSnippetPresetsTest {
    private static final String LABEL = "operator's \\\\path\\ ! $HOME $(echo wrong)";
    private static final String WORDS = "'one two' three\\ four";
    private static final ServerSnippets.Context CONTEXT = new ServerSnippets.Context(
            ShellTimeoutSettings.defaults(), Map.of(), values -> Map.of("label", LABEL, "words", WORDS));

    @TempDir Path directory;

    @ParameterizedTest
    @ValueSource(strings = {"readline-editing", "tmux-session-defaults"})
    void exportedPresetRendersTheSameCommand(String id) throws Exception {
        var library = new SnippetLibrary(directory);
        var builtIn = render(library, id);
        assertThat(builtIn).startsWith("command sh -c ").contains("install_block", id).doesNotContain("#~#", "@@");
        assertThat(library.exportBuiltIns().failures()).isEmpty();
        assertThat(render(library, id)).isEqualTo(builtIn);
    }

    @EnabledOnOs(OS.LINUX)
    @ParameterizedTest
    @ValueSource(strings = {"bash", "zsh", "fish"})
    void executesReviewedCommandsInDisposableHomes(String shell) throws Exception {
        var path = System.getenv("PATH").split(":");
        for (var tool : new String[] {shell, "python3", "tmux", "bash", "infocmp"}) {
            assumeTrue(Arrays.stream(path).anyMatch(dir -> Files.isExecutable(Path.of(dir, tool))), tool);
        }
        writeDrafts(directory);
        var verifier = Path.of(getClass().getResource("/cz/auderis/audatty/app/verify-generic-snippets.py").toURI());
        var log = directory.resolve("verification.log");
        var process = new ProcessBuilder("python3", verifier.toString(), directory.toString(), shell)
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            assertThat(process.waitFor(45, TimeUnit.SECONDS)).isTrue();
            assertThat(process.exitValue()).as("%s", Files.readString(log)).isZero();
        } finally {
            process.destroyForcibly();
        }
    }

    /** Export the same drafts for a separate Linux test environment when building on Windows. */
    public static void main(String[] args) throws Exception {
        writeDrafts(Files.createDirectories(Path.of(args[0])));
    }

    private static void writeDrafts(Path directory) throws Exception {
        var profile = directory.resolve("profile");
        var source = Files.createDirectories(profile.resolve("snippets/generic")).resolve("transport.sh");
        Files.writeString(source, """
                #~# audatty-snippet: transport
                #~# name: Variable transport
                #~# description: Check expression quoting through the login shell.
                #~# template-type: variables
                printf '%s\\n' @@{label}@@ @@{label@Q}@@ @@{audatty_shell}@@ @@{words@R}@@
                """);
        var library = new SnippetLibrary(profile);
        for (String id : new String[] {"readline-editing", "tmux-session-defaults", "transport"}) {
            Files.writeString(directory.resolve(id + ".draft"), render(library, id));
        }
        Files.writeString(directory.resolve("transport.expected"), LABEL + "\n" + SnippetShell.GENERIC.quote(LABEL) + "\ngeneric\none two\nthree four\n");
        for (String manager : new String[] {"systemd", "openrc", "upstart", "sysvinit"}) {
            var platform = new ServerSnippets.Context(ShellTimeoutSettings.defaults(), Map.of(),
                    values -> Map.of("platform_service_manager", manager, "service_name", "web server"));
            for (String id : new String[] {"service-status", "service-restart"}) {
                var template = library.load(new SnippetLibrary.Key(SnippetShell.GENERIC, id));
                Files.writeString(directory.resolve(id + "-" + manager + ".draft"),
                        ServerSnippets.render(library, template, null, platform));
            }
        }
    }

    private static String render(SnippetLibrary library, String id) throws Exception {
        var template = library.load(new SnippetLibrary.Key(SnippetShell.GENERIC, id));
        return ServerSnippets.render(library, template, null, CONTEXT);
    }
}
