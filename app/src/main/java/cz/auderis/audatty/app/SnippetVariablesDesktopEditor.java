package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.PlatformNotice;
import cz.auderis.audatty.app.gui.config.SnippetVariablesPanel;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ConfigurationTree;
import cz.auderis.audatty.settings.PlatformCatalog;
import cz.auderis.audatty.settings.ScopedInputSequences;
import cz.auderis.audatty.settings.ScopedInputSequences.Scope;
import java.awt.Component;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Connects a local variable editor to the existing settings transaction. */
final class SnippetVariablesDesktopEditor {
    @FunctionalInterface
    interface Commit {
        boolean save(Component owner, ApplicationSettings base, ConfigurationTree tree);
    }

    @FunctionalInterface
    interface Problem {
        void show(Component owner, String operation, String reason, String recovery);
    }

    private static final Logger log = LoggerFactory.getLogger(SnippetVariablesDesktopEditor.class);

    private SnippetVariablesDesktopEditor() {}

    static SnippetVariablesPanel view(Supplier<ApplicationSettings> settings, Scope scope, String label,
            Supplier<DesktopSnippetVariables.Profile> selectedProfile, BooleanSupplier current, boolean writable,
            Commit commit, Problem problem) {
        var editor = new SnippetVariablesPanel.Editor() {
            @Override public Map<String, String> values() {
                return local(settings.get().configurationTree());
            }

            private Map<String, String> local(ConfigurationTree tree) {
                var profile = selectedProfile == null ? null : selectedProfile.get();
                return profile == null ? tree.snippetVariables().values(scope) : profile.values(tree);
            }

            @Override public boolean save(Component owner, Map<String, String> baseline, Map<String, String> updated) {
                var base = settings.get();
                var tree = base.configurationTree();
                if (!current.getAsBoolean() || !local(tree).equals(baseline)) {
                    problem.show(owner, "Save snippet variables", "SNIPPET_VARIABLE_SCOPE_CHANGED",
                            "The scope or its saved variables changed. Reopen the editor and review the current values.");
                    return false;
                }
                var profile = selectedProfile == null ? null : selectedProfile.get();
                return commit.save(owner, base, profile == null ? DesktopSnippetVariables.edit(tree, scope, updated)
                        : profile.withValues(tree, updated));
            }

            @Override public void invalid(Component owner, String recovery) {
                problem.show(owner, "Save snippet variables", "INVALID_SNIPPET_VARIABLE", recovery);
            }
        };
        if (selectedProfile == null) {
            return new SnippetVariablesPanel(writable ? editor : null,
                    () -> scopeRows(settings.get().configurationTree(), scope, label, editor.values()),
                    "Variables saved at this scope");
        }
        return new SnippetVariablesPanel(writable ? editor : null, () -> {
            var profile = selectedProfile.get();
            if (profile == null) return List.of();
            var tree = settings.get().configurationTree();
            var labels = DesktopSnippetVariables.scopeLabels(profile, tree);
            var platform = profile.platform(tree);
            return profile.effective(tree, Map.of()).entrySet().stream().sorted(Map.Entry.comparingByKey())
                    .map(entry -> new SnippetVariablesPanel.Row(entry.getKey(), entry.getValue().value(),
                            DesktopSnippetVariables.source(entry.getValue(), labels, platform))).toList();
        }, "Effective variables", () -> {
            var profile = selectedProfile.get();
            if (profile == null) return "";
            var tree = settings.get().configurationTree();
            return PlatformNotice.describe(profile.platform(tree), tree.organization()).text();
        }, () -> {
            var profile = selectedProfile.get();
            if (profile == null) return;
            var tree = settings.get().configurationTree();
            PlatformNotice.describe(profile.platform(tree), tree.organization()).report(log);
        });
    }

    /** The values saved at one scope, and for a tag also those that its platform supplies. */
    private static List<SnippetVariablesPanel.Row> scopeRows(ConfigurationTree tree, Scope scope, String label,
                                                             Map<String, String> saved) {
        var rows = new TreeMap<String, SnippetVariablesPanel.Row>();
        if (scope.kind() == ScopedInputSequences.Kind.TAG) {
            tree.organization().tags().stream().filter(tag -> tag.id().equals(scope.id()) && tag.platform() != null)
                    .findFirst().ifPresent(tag -> {
                        var source = "Platform · " + PlatformCatalog.label(tag.platform());
                        PlatformCatalog.values(tag.platform()).forEach((key, value) ->
                                rows.put(key, new SnippetVariablesPanel.Row(key, value, source)));
                    });
        }
        saved.forEach((key, value) -> rows.put(key, new SnippetVariablesPanel.Row(key, value, label)));
        return List.copyOf(rows.values());
    }
}
