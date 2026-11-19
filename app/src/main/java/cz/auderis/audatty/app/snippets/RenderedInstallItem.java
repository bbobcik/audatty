package cz.auderis.audatty.app.snippets;

import java.util.Objects;
import java.util.Optional;
import java.util.Map;
import java.nio.charset.StandardCharsets;

/** Immutable rendered selection. A destination is literal Unix path data for the foreground account. */
public record RenderedInstallItem(SnippetLibrary.Key key, SnippetInstallSpec spec, SnippetLibrary.Source source,
                                  String body, Optional<String> destination, Map<String, SnippetLibrary.Source> provenance,
                                  Map<String, String> inputDigests) {
    public RenderedInstallItem(SnippetLibrary.Key key, SnippetInstallSpec spec, SnippetLibrary.Source source,
                               String body, Optional<String> destination) {
        this(key, spec, source, body, destination, Map.of("source", source),
                Map.of("source", SnippetInstallManifest.digest(body.getBytes(StandardCharsets.UTF_8))));
    }
    public RenderedInstallItem {
        Objects.requireNonNull(key);
        Objects.requireNonNull(spec);
        Objects.requireNonNull(source);
        Objects.requireNonNull(body);
        Objects.requireNonNull(destination);
        provenance = Map.copyOf(provenance);
        inputDigests = Map.copyOf(inputDigests);
        if (spec.kind() == SnippetInstallSpec.Kind.MANUAL_ONLY) throw new IllegalArgumentException("Manual-only snippet");
        if (spec.kind() == SnippetInstallSpec.Kind.FILE && destination.filter(SnippetInstallSpec::validFilePath).isEmpty()) {
            throw new IllegalArgumentException("A file requires a destination");
        }
        if (spec.kind() == SnippetInstallSpec.Kind.INSTALLER && destination.isPresent()) {
            throw new IllegalArgumentException("An installer declares its own effects");
        }
    }

    public boolean requiresForegroundDiscovery() {
        return spec.kind() == SnippetInstallSpec.Kind.INSTALLER && provenance.containsValue(SnippetLibrary.Source.LOCAL);
    }

    @Override public String toString() { return key.shell() + "/" + key.id() + " (" + source + ")"; }
}
