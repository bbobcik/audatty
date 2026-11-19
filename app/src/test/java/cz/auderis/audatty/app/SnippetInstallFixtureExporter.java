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
