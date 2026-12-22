package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.diagnostics.PlatformNotice;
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
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;

/** Owns inventory search, organizational views, and tag dialogs. */
final class ConnectionOrganizationDesktop {
    interface Access {
        ApplicationSettings settings();
        Optional<DefaultMutableTreeNode> selected();
        ConnectionNodeKey key(Object value);
        boolean canLeaveEditor();
        EffectiveConnectionSettings effectiveSettings(ServerNode server);
        TerminalPreferences ancestorTerminalPreferences(GroupNode group);
        boolean editable(ServerNode server);
        DefaultMutableTreeNode findNode(Object owner);
        void nodeChanged(DefaultMutableTreeNode node);
        void refreshVisuals();
        void showSelected(JFrame frame);
        DefaultMutableTreeNode root();
        List<ServerNode> servers();
        ConnectionNodeKey key(ServerNode server);
        GroupIdentity groupIdentity(GroupNode group);
        boolean groupExists(GroupIdentity group);
        boolean open(JFrame frame, ConnectionNodeKey key);
        boolean showEditor(JFrame frame, DefaultMutableTreeNode node);
        Optional<String> openBlocker(String source);
        InputSequenceCatalogEditor sequenceEditor(JFrame frame, String tagId);
        javax.swing.JComponent snippetVariables(JFrame frame, cz.auderis.audatty.settings.TagDefinition tag);
        boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish);
        void problem(Component owner, String operation, String reason, String recovery);
        ConnectionInventory readWithProgress(Component owner, Callable<ConnectionInventory> work) throws InterruptedException, ExecutionException;
    }

    private OrganizationSettings indexedOrganization;
    private OrganizationSettings.MembershipIndex tagMembership;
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
        var groupPaths = inventoryGroupPaths();
        int targets = results.size() + groups.size();
        String subject = targets != 1 ? targets + " selected connections and groups"
                : results.isEmpty() ? "group " + groupPaths.getOrDefault(groups.iterator().next(), "")
                : results.getFirst().name();
        var assignment = ConnectionTagDialog.assignment(owner, subject, organization.tags(), targets,
                tagUsage(organization, results, groups), results.isEmpty() ? java.util.Map.of() : groupPaths);
        if (assignment == null) {
            return false;
        }
        var profiles = results.stream().map(ConnectionInventory.Result::identity)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        var eligible = ConnectionInventory.capture(access.root()).availableProfiles();
        var selectedGroups = new HashSet<>(groups);
        selectedGroups.addAll(assignment.groups());
        try {
            var edited = organization;
            for (String tag : assignment.add()) {
                edited = edited.editMemberships(tag, profiles, selectedGroups, true, eligible::contains, access::groupExists);
            }
            for (String tag : assignment.remove()) {
                edited = edited.editMemberships(tag, profiles, selectedGroups, false, eligible::contains, access::groupExists);
            }
            if (!assignment.groups().isEmpty()) {
                for (String tag : assignment.ticked()) {
                    edited = edited.editMemberships(tag, Set.of(), assignment.groups(), true,
                            eligible::contains, access::groupExists);
                }
            }
            return access.commit(frame, owner, base, base.configurationTree().withOrganization(edited), () -> {});
        } catch (IllegalArgumentException failure) {
            access.problem(owner, "Edit tags", "INVALID_TAG_TARGET",
                    "A selected target changed or is ambiguous. Refresh the inventory and select it again.");
            return false;
        }
    }


    private static java.util.Map<String, ConnectionTagDialog.Usage> tagUsage(
            OrganizationSettings organization, List<ConnectionInventory.Result> results, Set<GroupIdentity> groups) {
        var index = organization.membershipIndex();
        var usage = new HashMap<String, ConnectionTagDialog.Usage>();
        var none = new ConnectionTagDialog.Usage(0, 0);
        for (var tag : organization.tags()) {
            int direct = 0;
            int inherited = 0;
            for (var result : results) {
                for (var membership : index.effectiveProfileTags(result.identity(), result.ancestors())) {
                    if (!membership.tagId().equals(tag.id())) continue;
                    if (membership.explicit()) direct++;
                    if (!membership.inheritedFrom().isEmpty()) inherited++;
                }
            }
            direct += (int) groups.stream().filter(group -> index.groupTags(group).contains(tag.id())).count();
            if (direct > 0 || inherited > 0) usage.put(tag.id(), new ConnectionTagDialog.Usage(direct, inherited));
            else usage.put(tag.id(), none);
        }
        return usage;
    }

    /** Names the connections and groups that carry a tag directly. */
    private List<String> taggedNames(cz.auderis.audatty.settings.TagDefinition tag) {
        var organization = access.settings().configurationTree().organization();
        var profiles = new HashMap<EffectiveConnectionExplanation.ProfileIdentity, String>();
        ConnectionInventory.capture(access.root()).search("")
                .forEach(result -> profiles.put(result.identity(), result.name()));
        var groups = inventoryGroupPaths();
        var names = new java.util.ArrayList<String>();
        organization.profileMemberships().stream().filter(member -> member.tagId().equals(tag.id()))
                .forEach(member -> names.add(profiles.getOrDefault(member.profile(), "Unavailable connection")));
        organization.groupMemberships().stream().filter(member -> member.tagId().equals(tag.id()))
                .forEach(member -> names.add("Group: " + groups.getOrDefault(member.group(), "unavailable")));
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    void manageConnectionTags(JFrame frame, Component owner) {
        TagManagerDialog.show(owner, () -> access.settings().configurationTree().organization(), this::taggedNames,
                (dialog, tag) -> editManagedTag(frame, dialog, tag),
                (dialog, tag) -> moveManagedTag(frame, dialog, tag),
                (dialog, tag) -> deleteManagedTag(frame, dialog, tag),
                tag -> access.sequenceEditor(frame, tag.id()), tag -> new cz.auderis.audatty.app.gui.config.ScopedNotificationsPanel(
                        tag.notifications(), () -> {
                            var settings = access.settings();
                            return settings.configurationTree().organization().inheritedTagNotifications(tag.id(),
                                    settings.systemPreferences().sessionAttention());
                        }, value -> saveTagNotifications(frame, owner, tag.id(), value)),
                tag -> access.snippetVariables(frame, tag));
    }

    private boolean saveTagNotifications(JFrame frame, Component owner, String id,
                                         cz.auderis.audatty.settings.SessionAttentionSettings policy) {
        var base = access.settings();
        var tree = base.configurationTree();
        var organization = tree.organization();
        var tag = organization.tags().stream().filter(candidate -> candidate.id().equals(id)).findFirst().orElse(null);
        if (tag == null) {
            access.problem(owner, "Edit notification policy", "TAG_UNAVAILABLE",
                    "This tag is no longer available. Reopen Manage Connection Tags and select a current tag.");
            return false;
        }
        var updated = tag.withNotifications(policy);
        return access.commit(frame, owner, base, tree.withOrganization(organization.withTag(updated)), () -> {});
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
        if (!ResizableOptionPane.confirm(owner, question, "Delete Tag", "Delete Tag", JOptionPane.WARNING_MESSAGE)) return;
        try {
            var repaired = TagRelationshipsDialog.repairRemoval(owner, organization, organization.views(), TagReference.Kind.TAG, tag.id());
            if (repaired != null) access.commit(frame, owner, base,
                    base.configurationTree().withOrganization(organization.withViews(repaired).withoutTag(tag.id()))
                            .withoutInputSequences(scope).withoutSnippetVariables(scope), () -> {});
        } catch (IllegalArgumentException failure) {
            access.problem(owner, "Delete tag", "TAG_REFERENCES_UNRESOLVED", "Review and repair the references to this tag before deleting it.");
        }
    }


    List<cz.auderis.audatty.settings.TagDefinition> tagsForTreeNode(DefaultMutableTreeNode node) {
        var organization = access.settings().configurationTree().organization();
        if (organization.tags().isEmpty()) {
            return List.of();
        }
        var userObject = node.getUserObject();
        var key = access.key(userObject);
        if (organization != indexedOrganization) {
            tagMembership = organization.membershipIndex();
            indexedOrganization = organization;
        }
        Set<String> ids;
        if (userObject instanceof GroupNode) {
            ids = tagMembership.groupTags(new GroupIdentity(key.sourceId(), key.nodeId()));
        } else if (userObject instanceof ServerNode) {
            ids = tagMembership.profileTags(new EffectiveConnectionExplanation.ProfileIdentity(key.sourceId(), key.nodeId()));
        } else {
            return List.of();
        }
        return organization.tags().stream().filter(tag -> ids.contains(tag.id())).toList();
    }

    void editSelectedConnectionTags(JFrame frame) {
        var selected = access.selected().orElse(null);
        if (selected != null && selected.getUserObject() instanceof GroupNode group) {
            var key = access.key(group);
            editConnectionTags(frame, frame, List.of(),
                    Set.of(new GroupIdentity(key.sourceId(), key.nodeId())));
            return;
        }
        if (selected != null && selected.getUserObject() instanceof ServerNode server) {
            var key = access.key(server);
            var profile = ConnectionInventory.capture(access.root()).search("").stream()
                    .filter(result -> result.key().equals(key) && !result.ambiguous()).findFirst();
            if (profile.isPresent()) {
                editConnectionTags(frame, frame, List.of(profile.get()), Set.of());
                return;
            }
        }
        access.problem(frame, "Edit tags", "NO_SAVED_TARGET",
                "Select a saved profile or group in the connection tree, then choose Edit Selected Tags.");
    }

    /** Compares the detected release with the platform of the connection, and saves a change only after approval. */
    void offerPlatform(JFrame frame, ServerNode server, SavedServerProfile reviewed, DesktopOperatorTools.Release read) {
        var release = read.release();
        var profile = inventoryRow(server, reviewed);
        if (profile == null) {
            platformTargetChanged(frame);
            return;
        }
        var tree = access.settings().configurationTree();
        var organization = tree.organization();
        var current = organization.platform(profile.identity(), profile.ancestors());
        var offer = PlatformDetection.offer(release, current, organization, profile.identity());
        var lines = new java.util.ArrayList<String>();
        lines.add("Connection: " + profile.name());
        if (offer instanceof PlatformDetection.Offer.Manual manual) {
            if (read.cause() != null) lines.add(read.cause());
            offerManualPlatform(frame, lines, release, manual.reason());
            return;
        }
        lines.add(current.status() == PlatformChoice.Status.NONE ? "Current platform: none"
                : PlatformNotice.describe(current, organization).text().replaceFirst("^Platform", "Current platform"));
        TagDefinition bound = null;
        List<TagDefinition> candidates = List.of();
        List<TagDefinition> replaced = List.of();
        switch (offer) {
            case PlatformDetection.Offer.Matches matches -> {
                lines.add(detected(matches.platform(), release));
                lines.add("The connection already has this platform. Nothing changes.");
                PlatformDetectionDialog.review(frame, lines, List.of(), null);
                return;
            }
            case PlatformDetection.Offer.Assign assign -> {
                lines.add(detected(assign.platform(), release));
                replaced = assign.replaced();
                candidates = assign.candidates();
                if (candidates.isEmpty()) {
                    bound = PlatformDetection.newTag(assign.platform(), organization);
                    lines.add("Create the tag “" + bound.label() + "” with this platform and assign it to the connection.");
                } else if (candidates.size() == 1) {
                    var kept = organization.membershipIndex().profileTags(profile.identity()).contains(candidates.getFirst().id());
                    lines.add((kept ? "Keep" : "Assign") + " the tag “" + candidates.getFirst().label()
                            + (kept ? "” on the connection." : "” to the connection."));
                }
            }
            case PlatformDetection.Offer.Bind bind -> {
                lines.add(detected(bind.platform(), release));
                replaced = bind.replaced();
                bound = bind.tag().withPlatform(bind.platform());
                lines.add("Set the platform " + PlatformCatalog.label(bind.platform()) + " on the existing tag “"
                        + bound.label() + "” and assign it to the connection.");
                lines.add("The tag is on " + assignments(organization, bound.id()) + ", which get the platform too.");
            }
            case PlatformDetection.Offer.Manual manual -> throw new IllegalStateException(manual.reason());
        }
        var inherited = organization.membershipIndex().effectiveProfileTags(profile.identity(), profile.ancestors()).stream()
                .filter(membership -> !membership.inheritedFrom().isEmpty())
                .map(OrganizationSettings.EffectiveMembership::tagId).collect(java.util.stream.Collectors.toSet());
        for (var previous : replaced) {
            lines.add("Remove the tag “" + previous.label() + "” from the connection.");
            var losses = PlatformDetection.losses(previous, tree);
            if (!losses.isEmpty() && !inherited.contains(previous.id())) {
                lines.add("The connection loses its " + String.join("; ", losses) + ".");
            }
        }
        int choice = PlatformDetectionDialog.review(frame, lines,
                candidates.stream().map(TagDefinition::label).toList(), "Apply Platform");
        if (choice < 0) return;
        var chosen = bound != null ? bound : candidates.get(choice);
        var base = access.settings();
        if (!base.configurationTree().organization().equals(organization)
                || !profile.equals(inventoryRow(server, reviewed))) {
            platformTargetChanged(frame);
            return;
        }
        var updated = PlatformDetection.apply(chosen, replaced, organization, profile.identity());
        access.commit(frame, frame, base, base.configurationTree().withOrganization(updated), () -> {});
    }

    private static String detected(TagPlatform platform, String release) {
        return "Detected: " + PlatformCatalog.label(platform) + " (" + release + ")";
    }

    private void offerManualPlatform(JFrame frame, List<String> lines, String release, String reason) {
        boolean unsupported = reason.equals(PlatformDetection.NOT_SUPPORTED);
        if (unsupported) lines.add("Detected: " + release);
        var recovery = OperationDiagnostics.report(log, "Detect platform", reason, unsupported
                ? "This distribution is not supported. Choose the closest platform by hand, or set the variables yourself."
                : "The platform could not be detected. Check that the profile can connect, or choose the platform by hand.");
        lines.add(recovery);
        if (PlatformDetectionDialog.manual(frame, lines, reason)) manageConnectionTags(frame, frame);
    }

    /** The inventory row of the connection while it is still the reviewed one, otherwise null. */
    private ConnectionInventory.Result inventoryRow(ServerNode server, SavedServerProfile reviewed) {
        if (access.findNode(server) == null || server.profile() != reviewed) return null;
        var key = access.key(server);
        return ConnectionInventory.capture(access.root()).search("").stream()
                .filter(result -> result.key().equals(key) && !result.ambiguous()).findFirst().orElse(null);
    }

    private void platformTargetChanged(JFrame frame) {
        access.problem(frame, "Detect platform", "PLATFORM_TARGET_CHANGED",
                "The connection or its tags changed, so nothing was saved. Run the detection again.");
    }

    private static String assignments(OrganizationSettings organization, String tagId) {
        long profiles = organization.profileMemberships().stream().filter(member -> member.tagId().equals(tagId)).count();
        long groups = organization.groupMemberships().stream().filter(member -> member.tagId().equals(tagId)).count();
        return profiles + (profiles == 1 ? " connection and " : " connections and ") + groups + (groups == 1 ? " group" : " groups");
    }

    void copyTimeoutToTag(JFrame frame) {
        if (!access.canLeaveEditor()) return;
        var selected = access.selected().map(DefaultMutableTreeNode::getUserObject).orElse(null);
        var source = switch (selected) {
            case ServerNode server when !server.isTemporary() -> access.effectiveSettings(server).terminalPreferences().shellTimeout();
            case GroupNode group -> group.terminalPreferences().applyTo(access.ancestorTerminalPreferences(group)).shellTimeout();
            case null, default -> null;
        };
        if (source == null) {
            access.problem(frame, "Copy shell timeout", "NO_TIMEOUT_SOURCE",
                    "Select a saved profile or group to copy its effective Shell Timeout settings.");
            return;
        }
        var base = access.settings();
        var tags = base.configurationTree().organization().tags();
        if (tags.isEmpty()) {
            access.problem(frame, "Copy shell timeout", "NO_TAGS", "Create a tag and assign it to the destination profiles.");
            return;
        }
        var choices = new javax.swing.JComboBox<>(tags.stream().map(cz.auderis.audatty.settings.TagDefinition::label).toArray(String[]::new));
        Object[] select = {"Review Profiles", "Cancel"};
        if (ResizableOptionPane.showOptionDialog(frame, HelpSurfaces.withHelp(new Object[]{"Copy the selected profile or group’s Shell Timeout settings to profiles with this tag.", choices}, "tags.copy-timeout"),
                "Copy Shell Timeout", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, select, select[0]) != 0) return;
        if (access.settings() != base) {
            access.problem(frame, "Copy shell timeout", "EDIT_STALE", "The configuration changed. Review the current settings and try again.");
            return;
        }
        var tag = tags.get(choices.getSelectedIndex());
        var memberships = base.configurationTree().organization().membershipIndex();
        var updated = new LinkedHashMap<ServerNode, SavedServerProfile>();
        var tree = base.configurationTree();
        for (var server : access.servers()) {
            var key = access.key(server);
            var identity = new EffectiveConnectionExplanation.ProfileIdentity(key.sourceId(), key.nodeId());
            if (!memberships.profileTags(identity).contains(tag.id()) || !access.editable(server)) continue;
            var previous = server.profile();
            var replacement = previous.withTerminalPreferences(previous.terminalPreferences().withShellTimeout(source));
            if (previous.equals(replacement)) continue;
            tree = server.persisted() ? GroupEdits.replaceProfile(tree, identity, previous, replacement)
                    : ConnectionTreeSnapshot.withImportedProfileOverlay(tree, server, replacement);
            updated.put(server, replacement);
        }
        if (updated.isEmpty()) {
            access.problem(frame, "Copy shell timeout", "NO_TIMEOUT_DESTINATIONS",
                    "Choose a tag with editable profiles whose Shell Timeout settings need to change.");
            return;
        }
        Object[] apply = {"Apply to " + updated.size() + (updated.size() == 1 ? " Profile" : " Profiles"), "Cancel"};
        var names = new javax.swing.JList<>(updated.values().stream().map(SavedServerProfile::name).toArray(String[]::new));
        names.setVisibleRowCount(Math.min(updated.size(), 8));
        if (ResizableOptionPane.showOptionDialog(frame,
                new Object[]{"Replace the Shell Timeout settings for these profiles?", new javax.swing.JScrollPane(names)},
                "Review Shell Timeout Changes", JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, apply, apply[1]) != 0) return;
        access.commit(frame, frame, base, tree, () -> {
            updated.forEach((server, profile) -> {
                server.profile(profile);
                var node = access.findNode(server);
                if (node != null) access.nodeChanged(node);
            });
            access.refreshVisuals();
            access.showSelected(frame);
        });
    }
}
