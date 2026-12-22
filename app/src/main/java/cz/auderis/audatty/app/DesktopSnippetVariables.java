package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.PlatformNotice;
import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.session.ExecutionContext;
import cz.auderis.audatty.app.snippets.SnippetFailure;
import cz.auderis.audatty.settings.ApplicationSettings;
import cz.auderis.audatty.settings.ConfigurationTree;
import cz.auderis.audatty.settings.EffectiveConnectionExplanation.ProfileIdentity;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.PlatformCatalog;
import cz.auderis.audatty.settings.PlatformChoice;
import cz.auderis.audatty.settings.ScopedInputSequences.Scope;
import cz.auderis.audatty.settings.ScopedSnippetVariables;
import cz.auderis.audatty.settings.VirtualServerOverlay;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.swing.tree.DefaultMutableTreeNode;

/** Maps a source-qualified desktop profile to saved variable scopes. */
final class DesktopSnippetVariables {
    private DesktopSnippetVariables() {}

    record Profile(ConnectionNodeKey key, DefaultMutableTreeNode row) {
        ServerNode server() { return (ServerNode) row.getUserObject(); }
        ProfileIdentity identity() { return new ProfileIdentity(key.sourceId(), key.nodeId()); }
        Scope scope() { return Scope.connection(identity()); }

        Optional<VirtualServerOverlay> overlay(ConfigurationTree tree) {
            return server().importedHost() == null ? Optional.empty()
                    : tree.overlay(key.sourceId(), server().importedHost().pattern());
        }

        Map<String, ScopedSnippetVariables.Effective> effective(ConfigurationTree tree, Map<String, String> dotenv) {
            return resolver(tree, identity(), groups(), importedValues(tree), dotenv);
        }

        PlatformChoice platform(ConfigurationTree tree) {
            return tree.organization().platform(identity(), groups());
        }

        private List<GroupIdentity> groups() {
            return Arrays.stream(row.getPath()).map(DefaultMutableTreeNode.class::cast)
                    .map(DefaultMutableTreeNode::getUserObject).filter(GroupNode.class::isInstance).map(GroupNode.class::cast)
                    .map(group -> new GroupIdentity(key.sourceId(), group.id())).toList();
        }

        private Map<String, String> importedValues(ConfigurationTree tree) {
            return server().persisted() ? null : overlay(tree).map(VirtualServerOverlay::snippetVariables).orElse(Map.of());
        }

        Map<String, String> values(ConfigurationTree tree) {
            var imported = importedValues(tree);
            return imported == null ? tree.snippetVariables().values(scope()) : imported;
        }

        ConfigurationTree withValues(ConfigurationTree tree, Map<String, String> values) {
            if (server().persisted()) return edit(tree, scope(), values);
            if (server().importedHost() == null) throw new IllegalStateException("This profile has no writable overlay.");
            var empty = VirtualServerOverlay.empty(key.sourceId(), server().importedHost().pattern());
            var updated = overlay(tree).orElse(empty).withSnippetVariables(values);
            var overlays = new ArrayList<>(tree.virtualServerOverlays());
            overlays.removeIf(existing -> existing.sourceId().equals(empty.sourceId()) && existing.serverKey().equals(empty.serverKey()));
            if (!updated.equals(empty)) overlays.add(updated);
            return tree.withVirtualServerOverlays(overlays);
        }
    }

    static ConfigurationTree edit(ConfigurationTree tree, Scope scope, Map<String, String> values) {
        return tree.withSnippetVariables(tree.snippetVariables().with(scope, values));
    }

    static SnippetFailure staleTarget() {
        return new SnippetFailure("SNIPPET_TARGET_STALE", null, 0,
                "The original session or its saved profile is unavailable. Reopen Server Snippets from a current connection.");
    }

    static ServerSnippets.Context capture(ApplicationSettings settings, ActiveSessionNode session,
                                          Function<ConnectionNodeKey, Optional<DefaultMutableTreeNode>> lookup) throws SnippetFailure {
        var context = session.coordinator().executionContext();
        var builtIns = new HashMap<String, String>();
        builtIns.put("audatty_app_name", settings.applicationName());
        builtIns.put("audatty_version", AudattyVersion.value());
        context.binding().ifPresent(binding -> {
            builtIns.put("audatty_host", binding.host());
            builtIns.put("audatty_port", Integer.toString(binding.port()));
            builtIns.put("audatty_username", binding.account());
        });
        if (context.environment() != ExecutionContext.Environment.UNSPECIFIED) {
            builtIns.put("audatty_environment", context.environment().name().toLowerCase(Locale.ROOT));
        }
        var tree = settings.configurationTree();
        var key = session.sequenceProfile();
        Function<Map<String, String>, Map<String, ScopedSnippetVariables.Effective>> effective =
                dotenv -> resolver(tree, null, List.of(), null, dotenv);
        var platform = PlatformChoice.none();
        if (key != null) {
            var profile = new Profile(key, lookup.apply(key).orElseThrow(DesktopSnippetVariables::staleTarget));
            builtIns.put("audatty_connection_name", profile.server().profile().name());
            var identity = profile.identity();
            var groups = profile.groups();
            var imported = profile.importedValues(tree);
            effective = dotenv -> resolver(tree, identity, groups, imported, dotenv);
            platform = profile.platform(tree);
        }
        var variables = effective;
        return new ServerSnippets.Context(session.coordinator().shellTimeoutSettings(), builtIns, dotenv ->
                variables.apply(dotenv).entrySet().stream().collect(Collectors.toUnmodifiableMap(Map.Entry::getKey,
                        entry -> entry.getValue().value())), PlatformNotice.describe(platform, tree.organization()));
    }

    /** The source of an effective value as the variable list names it. */
    static String source(ScopedSnippetVariables.Effective effective, Map<Scope, String> scopeLabels,
                         PlatformChoice platform) {
        return switch (effective.origin()) {
            case SCOPE -> scopeLabels.getOrDefault(effective.scope(), effective.scope().id());
            case DOTENV -> ".env";
            case PLATFORM -> "Platform · " + PlatformCatalog.label(platform.platform());
        };
    }

    static Map<Scope, String> scopeLabels(Profile profile, ConfigurationTree tree) {
        var labels = new HashMap<Scope, String>();
        labels.put(Scope.application(), "Application");
        labels.put(profile.scope(), "Connection · " + profile.server().profile().name());
        for (var part : profile.row().getPath()) {
            if (((DefaultMutableTreeNode) part).getUserObject() instanceof GroupNode group) {
                labels.put(Scope.group(new GroupIdentity(profile.key().sourceId(), group.id())), "Group · " + group.name());
            }
        }
        tree.organization().tags().forEach(tag -> labels.put(Scope.tag(tag.id()), "Tag · " + tag.label()));
        return labels;
    }

    private static Map<String, ScopedSnippetVariables.Effective> resolver(ConfigurationTree tree, ProfileIdentity identity,
            List<GroupIdentity> groups, Map<String, String> imported, Map<String, String> dotenv) {
        return tree.snippetVariables().resolve(identity, groups, tree.organization(), imported, dotenv);
    }
}
