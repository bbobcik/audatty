package cz.auderis.audatty.app;

import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.connection.*;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.*;
import org.slf4j.Logger;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.Component;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;

/** Owns inventory search, organizational views, and tag dialogs. */
final class ConnectionOrganizationDesktop {
    interface Access {
        ApplicationSettings settings();
        DefaultMutableTreeNode root();
        List<ServerNode> servers();
        ConnectionNodeKey key(ServerNode server);
        GroupIdentity groupIdentity(GroupNode group);
        boolean groupExists(GroupIdentity group);
        boolean open(JFrame frame, ConnectionNodeKey key);
        boolean showEditor(JFrame frame, DefaultMutableTreeNode node);
        Optional<String> openBlocker(String source);
        InputSequenceCatalogEditor sequenceEditor(JFrame frame, String tagId);
        boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish);
        void problem(Component owner, String operation, String reason, String recovery);
        ConnectionInventory readWithProgress(Component owner, Callable<ConnectionInventory> work) throws InterruptedException, ExecutionException;
    }

    private final Access access;
    private final Logger log;

    ConnectionOrganizationDesktop(Access access, Logger log) {
        this.access = access;
        this.log = log;
    }

    void showConnectionInventory(JFrame frame) {
        try {
            ConnectionInventoryDialog.show(frame, new ConnectionInventoryDialog.Actions(
                () -> captureOrganizationInventory(frame),
                result -> revealInventoryResult(frame, result),
                result -> ConnectionInventory.resolve(access.root(), result).isPresent()
                        && access.open(frame, result.key()),
                () -> access.settings().configurationTree().organization().tags(),
                (results, dialog) -> editConnectionTags(frame, dialog, results, Set.of()),
                dialog -> manageConnectionTags(frame, dialog),
                () -> access.settings().configurationTree().organization().views(),
                (dialog, criteria) -> {
                    var organization = access.settings().configurationTree().organization();
                    var rows = ConnectionInventory.capture(access.root()).search("");
                    var sources = rows.stream().map(result -> result.key().sourceId()).collect(java.util.stream.Collectors.toSet());
                    var groupPaths = inventoryGroupPaths();
                    return InventoryViewDialog.edit(dialog, criteria, organization, organization.views(), sources, groupPaths);
                },
                (dialog, views) -> saveConnectionViews(frame, dialog, views),
                result -> access.openBlocker(result.key().sourceId())));
        } catch (IllegalArgumentException failure) {
            access.problem(frame, "Read inventory", "INVALID_INVENTORY_CONFIGURATION",
                    "Find Saved Connections could not load the inventory filters. Check the saved tag relationships in Audatty settings and try again.");
        }
    }

    private ConnectionInventory captureOrganizationInventory(Component owner) {
        var external = new java.util.HashMap<ConnectionNodeKey, ServerNode.FileInventoryTarget>();
        for (var server : access.servers()) {
            if (server.inventoryTarget() != null) {
                external.put(access.key(server), server.inventoryTarget());
            }
        }
        var inventory = ConnectionInventory.capture(access.root(), access.settings().configurationTree().organization());
        try {
            return access.readWithProgress(owner,
                    () -> inventory.withFacets(key -> inventoryFacets(key, external.get(key))));
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
        } catch (java.util.concurrent.ExecutionException failure) {
            access.problem(owner, "Read inventory", "PROFILE_FACETS_UNAVAILABLE",
                    "Profile classifications could not be read. Reopen Find Saved Connections to try again.");
        }
        return inventory;
    }

    private static InventoryFacets inventoryFacets(ConnectionNodeKey key, ServerNode.FileInventoryTarget target) {
        var environment = InventoryFacet.Environment.valueOf(LocalEnvironmentSettings.read(key.externalForm()).name());
        return target == null
                ? InventoryFacets.fromSource(java.util.Map.of(), Set.of(), InventoryFacets.Freshness.UNKNOWN, environment)
                : InventoryFacets.fromSource(target.sourceProfile().facets(), target.sourceProfile().invalidFacets(),
                        target.state() == FileInventorySources.State.FRESH ? InventoryFacets.Freshness.FRESH
                                : InventoryFacets.Freshness.STALE, environment);
    }

    private java.util.Map<GroupIdentity, String> inventoryGroupPaths() {
        var groups = new LinkedHashMap<GroupIdentity, String>();
        var nodes = access.root().preorderEnumeration();
        while (nodes.hasMoreElements()) {
            var node = (DefaultMutableTreeNode) nodes.nextElement();
            if (node.getUserObject() instanceof GroupNode group) {
                var path = java.util.Arrays.stream(node.getPath()).map(DefaultMutableTreeNode.class::cast)
                        .map(DefaultMutableTreeNode::getUserObject).filter(GroupNode.class::isInstance)
                        .map(GroupNode.class::cast).map(GroupNode::name)
                        .collect(java.util.stream.Collectors.joining(" / "));
                groups.put(access.groupIdentity(group), path);
            }
        }
        return groups;
    }

    private boolean saveConnectionViews(JFrame frame, Component owner, ViewOrganization views) {
        var base = access.settings();
        try {
            var organization = base.configurationTree().organization().withViews(views);
            return access.commit(frame, owner, base, base.configurationTree().withOrganization(organization), () -> {});
        } catch (IllegalArgumentException failure) {
            access.problem(owner, "Save inventory view", "INVALID_INVENTORY_REFERENCES",
                    "Review and repair missing tag or predicate references, then save again.");
            return false;
        }
    }

    void manageTagRelationships(JFrame frame) {
        var base = access.settings();
        var organization = base.configurationTree().organization();
        try {
            var inventory = captureOrganizationInventory(frame);
            var rows = inventory.search("").stream().filter(result -> !result.ambiguous()).map(ConnectionInventory.Result::row).toList();
            var queryMatches = new HashMap<String, Set<EffectiveConnectionExplanation.ProfileIdentity>>();
            var updated = TagRelationshipsDialog.edit(frame, organization, organization.views(), rows,
                    (query, row) -> queryMatches.computeIfAbsent(query.text(), text -> inventory.search(text).stream()
                            .map(ConnectionInventory.Result::identity).collect(java.util.stream.Collectors.toUnmodifiableSet()))
                            .contains(row.identity()));
            if (updated != null) {
                access.commit(frame, frame, base,
                        base.configurationTree().withOrganization(organization.withViews(updated)), () -> {});
            }
        } catch (IllegalArgumentException failure) {
            access.problem(frame, "Tag relationships", "INVALID_TAG_RELATIONSHIP",
                    "Choose a different parent or repair references that would create a cycle.");
        }
    }

    private boolean revealInventoryResult(JFrame frame, ConnectionInventory.Result result) {
        var node = ConnectionInventory.resolve(access.root(), result).orElse(null);
        if (node == null) {
            OperationDiagnostics.report(log, "Find saved connections", "PROFILE_NO_LONGER_CURRENT",
                    "That profile changed or is unavailable. Choose a current result.");
            return false;
        }
        return access.showEditor(frame, node);
    }


    boolean editConnectionTags(JFrame frame, Component owner, List<ConnectionInventory.Result> results,
                                       Set<GroupIdentity> groups) {
        var base = access.settings();
        var organization = base.configurationTree().organization();
        if (organization.tags().isEmpty()) {
            access.problem(owner, "Edit tags", "NO_TAGS", "Create a tag using Manage Tags, then select the targets again.");
            return false;
        }
        var assignment = ConnectionTagDialog.assignment(owner, organization.tags(), results.size() + groups.size(),
                results.isEmpty() ? java.util.Map.of() : inventoryGroupPaths());
        if (assignment == null) {
            return false;
        }
        var profiles = results.stream().map(ConnectionInventory.Result::identity)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        var eligible = ConnectionInventory.capture(access.root()).availableProfiles();
        var selectedGroups = new HashSet<>(groups);
        selectedGroups.addAll(assignment.groups());
        try {
            var edited = organization.editMemberships(assignment.tagId(), profiles, selectedGroups, assignment.assign(),
                    eligible::contains, group -> access.groupExists(group));
            return access.commit(frame, owner, base, base.configurationTree().withOrganization(edited), () -> {});
        } catch (IllegalArgumentException failure) {
            access.problem(owner, "Edit tags", "INVALID_TAG_TARGET",
                    "A selected target changed or is ambiguous. Refresh the inventory and select it again.");
            return false;
        }
    }


    void manageConnectionTags(JFrame frame, Component owner) {
        TagManagerDialog.show(owner, () -> access.settings().configurationTree().organization(),
                (dialog, tag) -> editManagedTag(frame, dialog, tag),
                (dialog, tag) -> moveManagedTag(frame, dialog, tag),
                (dialog, tag) -> deleteManagedTag(frame, dialog, tag),
                tag -> access.sequenceEditor(frame, tag.id()));
    }

    private String editManagedTag(JFrame frame, Component owner, cz.auderis.audatty.settings.TagDefinition tag) {
        var base = access.settings();
        var organization = base.configurationTree().organization();
        if (tag != null && !organization.tags().contains(tag)) return null;
        try {
            var updated = ConnectionTagDialog.edit(owner, tag);
            if (updated == null) return null;
            return access.commit(frame, owner, base,
                    base.configurationTree().withOrganization(organization.withTag(updated)), () -> {}) ? updated.id() : null;
        } catch (IllegalArgumentException failure) {
            access.problem(owner, "Manage tags", "INVALID_TAG",
                    "Choose a unique tag name of 1 to 60 characters and try again.");
            return null;
        }
    }

    private void moveManagedTag(JFrame frame, Component owner, cz.auderis.audatty.settings.TagDefinition tag) {
        var base = access.settings();
        var organization = base.configurationTree().organization();
        if (!organization.tags().contains(tag)) return;
        try {
            var inventory = captureOrganizationInventory(frame);
            var rows = inventory.search("").stream().filter(result -> !result.ambiguous()).map(ConnectionInventory.Result::row).toList();
            var queryMatches = new HashMap<String, Set<EffectiveConnectionExplanation.ProfileIdentity>>();
            var updated = TagRelationshipsDialog.editParent(owner, organization, organization.views(), rows,
                    (query, row) -> queryMatches.computeIfAbsent(query.text(), text -> inventory.search(text).stream()
                            .map(ConnectionInventory.Result::identity).collect(java.util.stream.Collectors.toUnmodifiableSet()))
                            .contains(row.identity()), tag);
            if (updated != null) access.commit(frame, owner, base,
                    base.configurationTree().withOrganization(organization.withViews(updated)), () -> {});
        } catch (IllegalArgumentException failure) {
            access.problem(owner, "Move tag", "INVALID_TAG_PARENT", "Choose a parent outside the selected tag’s descendants.");
        }
    }

    private void deleteManagedTag(JFrame frame, Component owner, cz.auderis.audatty.settings.TagDefinition tag) {
        var base = access.settings();
        var organization = base.configurationTree().organization();
        if (!organization.tags().contains(tag)) return;
        var scope = ScopedInputSequences.Scope.tag(tag.id());
        var question = base.configurationTree().inputSequenceCatalog().entries(scope).isEmpty()
                ? "Remove this tag from all profiles and groups?"
                : "Remove this tag and its input sequences from all profiles and groups?";
        var answer = ResizableOptionPane.showConfirmDialog(owner, question,
                "Delete Tag", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) return;
        try {
            var repaired = TagRelationshipsDialog.repairRemoval(owner, organization, organization.views(), TagReference.Kind.TAG, tag.id());
            if (repaired != null) access.commit(frame, owner, base,
                    base.configurationTree().withOrganization(organization.withViews(repaired).withoutTag(tag.id()))
                            .withoutInputSequences(scope), () -> {});
        } catch (IllegalArgumentException failure) {
            access.problem(owner, "Delete tag", "TAG_REFERENCES_UNRESOLVED", "Review and repair the references to this tag before deleting it.");
        }
    }

}
