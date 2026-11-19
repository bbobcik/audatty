import cz.auderis.audatty.app.snippets.*;
import java.nio.file.*;
import java.util.*;
import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.settings.ShellTimeoutSettings;

/** Emits public-API fixtures for the disposable Unix PTY acceptance test. */
class SnippetInstallFixture {
    public static void main(String[] args) throws Exception {
        var output = Files.createDirectories(Path.of(args[0]));
        var file = new SnippetInstallSpec(SnippetInstallSpec.Kind.FILE, Optional.of("~/Test dir/Report's file"));
        var installer = new SnippetInstallSpec(SnippetInstallSpec.Kind.INSTALLER, Optional.empty());
        var child = """
                case "$1" in
                  inspect) audatty-install-report effect demo current "$HOME/fixture" 'Read-only fixture' ;;
                  apply) audatty-install-report result demo current ;;
                esac
                """;
        var items = List.of(new RenderedInstallItem(new SnippetLibrary.Key(SnippetShell.GENERIC, "file"), file,
                        SnippetLibrary.Source.LOCAL, "literal ' café\\$\n", file.suggestedPath()),
                new RenderedInstallItem(new SnippetLibrary.Key(SnippetShell.GENERIC, "check"), installer,
                        SnippetLibrary.Source.LOCAL, child, Optional.empty()));
        var bundle = SnippetInstallBundle.prepare(UUID.fromString("12345678-1234-1234-1234-123456789abc"), items);
        Files.writeString(output.resolve("bundle.sh"), bundle.script());
        Files.writeString(output.resolve("launch.txt"), bundle.command());
        String partial = """
                case "$1" in
                  inspect)
                    audatty-install-report effect first current "$HOME/first" 'First fixture'
                    audatty-install-report effect second current "$HOME/second" 'Second fixture' ;;
                  apply)
                    audatty-install-report result first installed
                    audatty-install-report result second skipped ;;
                esac
                """;
        var custom = new RenderedInstallItem(new SnippetLibrary.Key(SnippetShell.GENERIC, "partial"), installer,
                SnippetLibrary.Source.LOCAL, partial, Optional.empty());
        Files.writeString(output.resolve("partial.sh"), SnippetInstallBundle.prepare(
                UUID.fromString("12345678-1234-1234-1234-123456789abc"), List.of(custom)).script());
        var library = new SnippetLibrary(output.resolve("empty-profile"));
        var context = new ServerSnippets.Context(ShellTimeoutSettings.defaults(), Map.of(), vars -> vars);
        for (var shell : SnippetShell.values()) {
            var presets = new ArrayList<RenderedInstallItem>();
            for (var entry : library.list(shell)) {
                presets.add(ServerSnippets.renderForInstall(library, library.load(entry.key()),
                        "ssh-ed25519 AAAAFixture fixture", context, Optional.empty()));
            }
            var batch = SnippetInstallBundle.prepare(UUID.fromString("12345678-1234-1234-1234-123456789abc"), presets);
            Files.writeString(output.resolve("presets-" + shell.directory() + ".sh"), batch.script());
            if (shell == SnippetShell.BASH) {
                for (var item : presets) {
                    var single = SnippetInstallBundle.prepare(UUID.fromString("12345678-1234-1234-1234-123456789abc"), List.of(item));
                    Files.writeString(output.resolve("bash-" + item.key().id() + ".sh"), single.script());
                }
            }
        }
    }
}
