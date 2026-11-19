package cz.auderis.audatty.app.snippets;

import java.util.Objects;
import java.util.Optional;

/** Immutable rendered selection. A destination is literal Unix path data for the foreground account. */
public record RenderedInstallItem(SnippetLibrary.Key key, SnippetInstallSpec spec, SnippetLibrary.Source source,
                                  String body, Optional<String> destination) {
    public RenderedInstallItem {
        Objects.requireNonNull(key);
        Objects.requireNonNull(spec);
        Objects.requireNonNull(source);
        Objects.requireNonNull(body);
        Objects.requireNonNull(destination);
        if (spec.kind() == SnippetInstallSpec.Kind.MANUAL_ONLY) throw new IllegalArgumentException("Manual-only snippet");
        if (spec.kind() == SnippetInstallSpec.Kind.FILE && destination.filter(SnippetInstallSpec::validFilePath).isEmpty()) {
            throw new IllegalArgumentException("A file requires a destination");
        }
        if (spec.kind() == SnippetInstallSpec.Kind.INSTALLER && destination.isPresent()) {
            throw new IllegalArgumentException("An installer declares its own effects");
        }
    }

    @Override public String toString() { return key.shell() + "/" + key.id() + " (" + source + ")"; }
}
