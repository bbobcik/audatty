package cz.auderis.audatty.app.snippets;

import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.ssh.SshEnrollmentKey;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Loads and renders a selection independently of Swing. */
public final class SnippetInstallPreparation {
    private SnippetInstallPreparation() {}
    public record Selection(SnippetLibrary.Entry expected, Optional<String> destination) {}

    public static SnippetInstallRequest capture(SnippetLibrary library, List<Selection> selections,
                                                Path publicKey, ServerSnippets.Context context) throws SnippetFailure {
        var items = new ArrayList<RenderedInstallItem>();
        for (var selected : selections) {
            var entry = selected.expected();
            var template = library.load(entry.key());
            if (!template.installSpec().equals(entry.installSpec()) || !Objects.equals(template.localFile(), entry.localFile())
                    || !template.type().equals(entry.type()) || !template.name().equals(entry.name())
                    || !template.description().equals(entry.description())) {
                throw new SnippetFailure("SNIPPET_CHANGED", template.sourcePath(), 0, "Reopen the wizard and review the updated snippet.");
            }
            String key = "public-key".equals(template.type()) ? readKey(publicKey) : null;
            items.add(ServerSnippets.renderForInstall(library, template, key, context, selected.destination()));
        }
        return new SnippetInstallRequest(items);
    }

    private static String readKey(Path path) throws SnippetFailure {
        if (path == null) throw new SnippetFailure("SNIPPET_KEY_REQUIRED", null, 0, "Choose an OpenSSH public-key file.");
        try { return SshEnrollmentKey.readPublicLine(path); }
        catch (IOException invalid) {
            throw new SnippetFailure("SNIPPET_KEY_UNAVAILABLE", path, 0, "Choose a readable OpenSSH public-key file.");
        }
    }
}
