package cz.auderis.audatty.app.snippets;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;

/** Exact shipped sources are recognizable even when installed without their metadata. */
public final class SnippetLegacyCatalog {
    private SnippetLegacyCatalog() {}
    public record Signature(SnippetShell shell, String id, String digest, String body) {
        @Override public String toString() { return "Legacy " + shell + "/" + id; }
    }
    public static List<Signature> signatures() throws SnippetFailure {
        var library = new SnippetLibrary(Path.of("."));
        var signatures = new ArrayList<Signature>();
        for (var shell : SnippetShell.values()) {
            if (shell == SnippetShell.GENERIC) continue;
            for (var id : List.of("shell-integration", "color-prompt", "timeout")) {
                if (id.equals("timeout") && shell != SnippetShell.BASH) continue;
                var template = library.loadBuiltIn(new SnippetLibrary.Key(shell, id));
                signatures.add(new Signature(shell, id, SnippetInstallManifest.digest(template.body().getBytes(StandardCharsets.UTF_8)), template.body()));
            }
        }
        return List.copyOf(signatures);
    }
}
