package cz.auderis.audatty.app.snippets;

import java.util.List;

/** Captured local selection, without exposing rendered values in diagnostics. */
public record SnippetInstallRequest(List<RenderedInstallItem> items) {
    public SnippetInstallRequest { items = List.copyOf(items); }
    @Override public String toString() { return "Prepared selection (" + items.size() + " items)"; }
}
