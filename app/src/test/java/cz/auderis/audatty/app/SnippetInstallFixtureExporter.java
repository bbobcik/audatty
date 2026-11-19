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
    }
}
