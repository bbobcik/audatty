package cz.auderis.audatty.app.snippets;

import java.util.List;

/** Captured local selection, without exposing rendered values in diagnostics. */
public record SnippetInstallRequest(List<RenderedInstallItem> items, List<SnippetMigrationChoice> migrations) {
    public SnippetInstallRequest(List<RenderedInstallItem> items) { this(items, List.of()); }
    public SnippetInstallRequest { items = List.copyOf(items); migrations = List.copyOf(migrations); }
    @Override public String toString() { return "Prepared selection (" + items.size() + " items)"; }
}
