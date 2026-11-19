package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.config.SnippetVariablesPanel;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ConfigurationTree;
import cz.auderis.audatty.settings.ScopedInputSequences.Scope;
import java.awt.Component;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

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
        return new SnippetVariablesPanel(writable ? editor : null, () -> {
            if (selectedProfile == null) return editor.values().entrySet().stream().sorted(Map.Entry.comparingByKey())
                    .map(entry -> new SnippetVariablesPanel.Row(entry.getKey(), entry.getValue(), label)).toList();
            var profile = selectedProfile.get();
            if (profile == null) return List.of();
            var tree = settings.get().configurationTree();
            var labels = DesktopSnippetVariables.scopeLabels(profile, tree);
            return profile.effective(tree, Map.of()).entrySet().stream().sorted(Map.Entry.comparingByKey())
                    .map(entry -> new SnippetVariablesPanel.Row(entry.getKey(), entry.getValue().value(),
                            labels.getOrDefault(entry.getValue().scope(), entry.getValue().scope().id()))).toList();
        }, selectedProfile == null ? "Variables saved at this scope" : "Effective saved variables");
    }
}
