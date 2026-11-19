package cz.auderis.audatty.app;

import cz.auderis.audatty.app.snippets.*;
import java.nio.file.*;
import java.util.*;

/** Deterministic scripts consumed by the disposable Unix PTY checks. */
public final class SnippetInstallFixtureExporter {
    public static void main(String[] args) throws Exception {
        var output = Files.createDirectories(Path.of(args[0]));
        var key = new SnippetInstallPlan.Key(UUID.fromString("12345678-1234-1234-1234-123456789abc"), 1);
        var spec = new SnippetInstallSpec(SnippetInstallSpec.Kind.FILE, Optional.of("~/Report file"));
        var request = new SnippetInstallRequest(List.of(new RenderedInstallItem(new SnippetLibrary.Key(SnippetShell.GENERIC, "report"),
                spec, SnippetLibrary.Source.LOCAL, "fixture café\n", spec.suggestedPath())));
        var bundle = SnippetInstallBundle.prepare(key, request, Optional.empty());
        Files.writeString(output.resolve("inspect.txt"), bundle.inspectCommand());
        Files.writeString(output.resolve("discovery.txt"), SnippetInstallBundle.discoveryCommand(key));
        var plan = new SnippetInstallPlan(key, null, null, null, "a".repeat(64));
        Files.writeString(output.resolve("apply.txt"), bundle.applyCommand(plan));
        Files.writeString(output.resolve("runner.sh"), bundle.script());
        var installer = new SnippetInstallSpec(SnippetInstallSpec.Kind.INSTALLER, Optional.empty());
        var child = """
                case "$1" in
                  inspect) printf retained >"$AUDATTY_INSTALL_WORK/retained"; audatty-install-report effect fixture create "$HOME/custom-fixture" 'Custom v1 fixture' ;;
                  apply) [ "$(cat "$AUDATTY_INSTALL_WORK/retained")" = retained ] && [ ! -e "$HOME/custom-fixture" ] || exit 1
                         printf installed >"$HOME/custom-fixture"; audatty-install-report result fixture installed ;;
                esac
                """;
        var customRequest = new SnippetInstallRequest(List.of(new RenderedInstallItem(new SnippetLibrary.Key(SnippetShell.GENERIC, "custom"),
                installer, SnippetLibrary.Source.LOCAL, child, Optional.empty())));
        var custom = SnippetInstallBundle.prepare(key, customRequest, Optional.of(new SnippetInstallPlan.Context("demo", "host", "/demo", "bash", "b".repeat(64), "/demo", "/demo")));
        Files.writeString(output.resolve("custom-inspect.txt"), custom.inspectCommand());
        Files.writeString(output.resolve("custom-apply.txt"), custom.applyCommand(plan));
        Files.writeString(output.resolve("custom-runner.sh"), custom.script());
        Files.writeString(output.resolve("custom-saved.sh"), SnippetInstallBundle.prepare(key.run(), customRequest.items()).script());
        var aliasItems = new ArrayList<>(request.items());
        aliasItems.add(new RenderedInstallItem(new SnippetLibrary.Key(SnippetShell.GENERIC, "custom"), installer, SnippetLibrary.Source.LOCAL,
                child.replace("$HOME/custom-fixture", "$HOME/alias/Report file"), Optional.empty()));
        var alias = SnippetInstallBundle.prepare(key, new SnippetInstallRequest(aliasItems), Optional.of(new SnippetInstallPlan.Context("demo", "host", "/demo", "bash", "b".repeat(64), "/demo", "/demo")));
        Files.writeString(output.resolve("alias-inspect.txt"), alias.inspectCommand());
        Files.writeString(output.resolve("alias-runner.sh"), alias.script());
        var pairItems = new ArrayList<>(request.items());
        var secondSpec = new SnippetInstallSpec(SnippetInstallSpec.Kind.FILE, Optional.of("~/Second file"));
        pairItems.add(new RenderedInstallItem(new SnippetLibrary.Key(SnippetShell.GENERIC, "second"), secondSpec,
                SnippetLibrary.Source.LOCAL, "second fixture\n", secondSpec.suggestedPath()));
        var pair = SnippetInstallBundle.prepare(key, new SnippetInstallRequest(pairItems), Optional.empty());
        Files.writeString(output.resolve("pair-inspect.txt"), pair.inspectCommand());
        Files.writeString(output.resolve("pair-apply.txt"), pair.applyCommand(plan));
        Files.writeString(output.resolve("pair-runner.sh"), pair.script());
        for (var signature : SnippetLegacyCatalog.signatures()) {
            if (signature.id().equals("shell-integration")) Files.writeString(output.resolve("legacy-" + signature.shell().directory() + ".txt"), signature.body());
        }
        var library = new SnippetLibrary(output.resolve("empty-profile"));
        var context = new cz.auderis.audatty.app.gui.editor.ServerSnippets.Context(
                cz.auderis.audatty.settings.ShellTimeoutSettings.defaults(), Map.of(), values -> values);
        for (var shell : List.of(SnippetShell.BASH, SnippetShell.ZSH, SnippetShell.FISH)) {
            var items = new ArrayList<RenderedInstallItem>();
            for (var id : shell == SnippetShell.BASH ? List.of("shell-integration", "timeout") : List.of("shell-integration"))
                items.add(cz.auderis.audatty.app.gui.editor.ServerSnippets.renderForInstall(library,
                        library.loadBuiltIn(new SnippetLibrary.Key(shell, id)), null, context, Optional.empty()));
            items.add(cz.auderis.audatty.app.gui.editor.ServerSnippets.renderForInstall(library,
                    library.loadBuiltIn(new SnippetLibrary.Key(SnippetShell.GENERIC, "tmux-session-defaults")), null, context, Optional.empty()));
            var builtIn = SnippetInstallBundle.prepare(key, new SnippetInstallRequest(items), Optional.empty());
            Files.writeString(output.resolve("builtin-" + shell.directory() + "-inspect.txt"), builtIn.inspectCommand());
            Files.writeString(output.resolve("builtin-" + shell.directory() + "-apply.txt"), builtIn.applyCommand(plan));
        }
    }
}
