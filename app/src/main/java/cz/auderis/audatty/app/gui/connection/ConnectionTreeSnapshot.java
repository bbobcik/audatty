package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.settings.*;
import javax.swing.tree.DefaultMutableTreeNode;
import java.util.*;

/** Converts connection tree state and its persisted representation. */
public final class ConnectionTreeSnapshot {
    private ConnectionTreeSnapshot() { }

    public static EffectiveConnectionExplanation explainEffectiveSettings(ApplicationSettings settings, List<ConnectionGroup> ancestors,
                                                                    ServerNode server, List<ServerNode> candidates) {
        var identity = new EffectiveConnectionExplanation.ProfileIdentity(server.sourceId(), server.profile().id());
        if (!candidates.contains(server)) {
            return new EffectiveConnectionExplanation(identity, server.profile().name(),
                    EffectiveConnectionExplanation.SourceState.UNAVAILABLE, List.of(), List.of());
        }
        if (!isUniqueProfile(server, candidates)) {
            return new EffectiveConnectionExplanation(identity, server.profile().name(),
                    EffectiveConnectionExplanation.SourceState.AMBIGUOUS, List.of(), server.sourceDirectives());
        }
        boolean overlay = server.importedHost() != null && settings.configurationTree()
                .overlay(server.sourceId(), server.importedHost().pattern()).isPresent();
        var explanation = EffectiveConnectionExplainer.explain(settings, ancestors, server.profile(),
                server.sourceId(), server.importedHost(), overlay, server.sourceDirectives());
        if (server.inventoryTarget() == null) {
            return explanation;
        }
        var origin = new EffectiveConnectionExplanation.Origin(EffectiveConnectionExplanation.Layer.IMPORT,
                server.sourceId(), server.profile().id(), "File inventory", EffectiveConnectionExplanation.Ownership.EXTERNAL_READ_ONLY);
        var fields = explanation.entries().stream().map(entry -> switch (entry.id()) {
            case "ssh.host", "ssh.port", "ssh.username" ->
                    new EffectiveConnectionExplanation.Entry(entry.id(), entry.label(), entry.value(), origin);
            default -> entry;
        }).toList();
        var state = server.inventoryTarget().state() == FileInventorySources.State.FRESH
                ? EffectiveConnectionExplanation.SourceState.SOURCE_CURRENT : EffectiveConnectionExplanation.SourceState.SOURCE_STALE;
        return new EffectiveConnectionExplanation(explanation.profile(), explanation.profileName(), state, fields,
                explanation.unsupportedDirectives());
    }

    public static boolean isUniqueProfile(ServerNode server, List<ServerNode> candidates) {
        return candidates.stream().filter(candidate -> candidate.sourceId().equals(server.sourceId())
                && candidate.profile().id().equals(server.profile().id())).limit(2).count() == 1;
    }

    public static DefaultMutableTreeNode toTree(ConnectionGroup group) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(new GroupNode(group.id(), group.name(), group.terminalPreferences(), group.authenticationSettings(), group.sourceType(), true));
        for (ConnectionGroup childGroup : group.groups()) {
            node.add(toTree(childGroup));
        }
        for (SavedServerProfile server : group.servers()) {
            node.add(new DefaultMutableTreeNode(new ServerNode(server)));
        }
        return node;
    }

    public static ConnectionGroup toConnectionGroup(GroupNode groupNode, DefaultMutableTreeNode treeNode) {
        List<ConnectionGroup> groups = new ArrayList<>();
        List<SavedServerProfile> servers = new ArrayList<>();
        for (int i = 0; i < treeNode.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) treeNode.getChildAt(i);
            Object userObject = child.getUserObject();
            if (userObject instanceof GroupNode childGroup && childGroup.persisted()) {
                groups.add(toConnectionGroup(childGroup, child));
            } else if (userObject instanceof ServerNode serverNode && serverNode.persisted()) {
                servers.add(serverNode.profile());
            }
        }
        return new ConnectionGroup(groupNode.id(), groupNode.name(), groupNode.terminalPreferences(), groupNode.authenticationSettings(), groups, servers, groupNode.sourceType());
    }

    public static List<VirtualServerOverlay> virtualServerOverlays(ApplicationSettings settings, List<ServerNode> servers) {
        var stored = settings.configurationTree().virtualServerOverlays();
        var updated = new LinkedHashMap<OverlayAddress, VirtualServerOverlay>();
        var ambiguous = new HashSet<OverlayAddress>();
        for (ServerNode server : servers) {
            if (server.importedHost() == null) {
                continue;
            }
            var address = new OverlayAddress(server.sourceId(), server.importedHost().pattern());
            var overlay = overlayWithLocalMetadata(settings.configurationTree(), address, server.profile());
            if (updated.putIfAbsent(address, overlay) != null) {
                ambiguous.add(address);
            }
        }
        var seen = new HashSet<OverlayAddress>();
        for (VirtualServerOverlay overlay : stored) {
            var address = new OverlayAddress(overlay.sourceId(), overlay.serverKey());
            if (!seen.add(address)) {
                ambiguous.add(address);
            }
        }
        ambiguous.forEach(updated::remove);
        List<VirtualServerOverlay> merged = new ArrayList<>();
        for (VirtualServerOverlay overlay : stored) {
            var address = new OverlayAddress(overlay.sourceId(), overlay.serverKey());
            var replacement = updated.remove(address);
            merged.add(replacement == null ? overlay : replacement);
        }
        updated.forEach((address, overlay) -> {
            if (!overlay.equals(VirtualServerOverlay.empty(address.sourceId(), address.serverKey()))) {
                merged.add(overlay);
            }
        });
        return merged;
    }

    public static boolean overlayMatches(VirtualServerOverlay overlay, String sourceId, String serverKey) {
        return overlay.sourceId().equals(sourceId) && overlay.serverKey().equals(serverKey);
    }

    private record OverlayAddress(String sourceId, String serverKey) { }

    private static VirtualServerOverlay overlayFor(OverlayAddress address, SavedServerProfile profile) {
        return new VirtualServerOverlay(address.sourceId(), address.serverKey(), profile.presentationTitle(),
                profile.terminalPreferences(), profile.mcpAccessEnabled(), profile.mcpAccessPreset(),
                profile.antiIdleSettings(), profile.keepaliveSettings(), profile.portForwardingRules());
    }

    private static VirtualServerOverlay overlayWithLocalMetadata(ConfigurationTree tree, OverlayAddress address,
                                                                 SavedServerProfile profile) {
        var updated = overlayFor(address, profile);
        return tree.overlay(address.sourceId(), address.serverKey()).map(previous ->
                updated.withSequenceEntries(previous.sequenceEntries()).withDisplayAppearances(previous.displayAppearances())
                        .withSnippetVariables(previous.snippetVariables()))
                .orElse(updated);
    }

    public static ConfigurationTree withImportedProfileOverlay(ConfigurationTree tree, ServerNode server, SavedServerProfile profile) {
        var address = new OverlayAddress(server.sourceId(), server.importedHost().pattern());
        var overlay = overlayWithLocalMetadata(tree, address, profile);
        var overlays = new ArrayList<>(tree.virtualServerOverlays());
        for (int index = 0; index < overlays.size(); index++) {
            if (overlayMatches(overlays.get(index), address.sourceId(), address.serverKey())) {
                overlays.set(index, overlay);
                overlay = null;
                break;
            }
        }
        if (overlay != null) {
            overlays.add(overlay);
        }
        return tree.withVirtualServerOverlays(overlays);
    }
}
