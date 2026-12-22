package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.connection.ConnectionNodeKey;
import cz.auderis.audatty.app.gui.editor.ServerSnippets;
import cz.auderis.audatty.app.gui.connection.GroupNode;
import cz.auderis.audatty.app.gui.connection.ServerNode;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.app.gui.session.InputTargetControl;
import cz.auderis.audatty.app.snippets.SnippetFailure;
import cz.auderis.audatty.settings.*;
import org.slf4j.Logger;

import javax.swing.JFrame;
import javax.swing.tree.DefaultMutableTreeNode;
import java.awt.Component;
import java.awt.Font;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

/** Owns desktop input-sequence resolution, editing, and the session-bound dialog. */
final class InputSequenceDesktop {
    interface Access {
        ApplicationSettings settings();
        Optional<ActiveSessionNode> selectedSession();
        boolean contains(ActiveSessionNode session);
        SensitiveTextVault vault();
        Font font();
        Optional<DefaultMutableTreeNode> uniqueProfileRow(ConnectionNodeKey key);
        ConnectionNodeKey key(ServerNode server);
        boolean editable(ServerNode server);
        boolean groupExists(GroupIdentity id);
        boolean references(String id);
        boolean acceptsSessions();
        boolean writable(Component owner);
        boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish);
        void problem(Component owner, String operation, String reason, String recovery);
    }

    private record SequenceOverlay(String sourceId, String serverKey) {}
    private final Access access;
    private final Logger log;
    private InputSequenceDialog inputSequenceDialog;

    InputSequenceDesktop(Access access, Logger log) { this.access = access; this.log = log; }

    boolean canClose() { return inputSequenceDialog == null || inputSequenceDialog.canClose(); }
    void refreshTarget() { if (inputSequenceDialog != null) inputSequenceDialog.refreshTarget(); }

    private static boolean overlayMatches(VirtualServerOverlay overlay, String sourceId, String serverKey) {
        return overlay.sourceId().equals(sourceId) && overlay.serverKey().equals(serverKey);
    }

    /**
     * Shows the show input sequences UI or diagnostic view.
     */
    void showInputSequences(JFrame frame) {
        showInputSequences(frame, null);
    }

    void showInputSequences(JFrame frame, ActiveSessionNode detachedTarget) {
        log.info("Input sequences requested");
        if (inputSequenceDialog == null) {
            inputSequenceDialog = new InputSequenceDialog(frame, new InputTargetControl(access::selectedSession),
                    this::effectiveSequences, access.vault(),
                    (session, choice, current) -> setSequenceValue(frame, session, choice, current), this::sequenceVariables);
        }
        inputSequenceDialog.selectFrom(detachedTarget == null ? access::selectedSession
                : () -> access.contains(detachedTarget) ? Optional.of(detachedTarget) : Optional.empty(), detachedTarget != null);
        inputSequenceDialog.setFixedWidthFont(access.font());
        inputSequenceDialog.showDialog();
    }

    private ServerSnippets.Context sequenceVariables(ActiveSessionNode session) throws SnippetFailure {
        try {
            return DesktopSnippetVariables.capture(access.settings(), session, access::uniqueProfileRow);
        } catch (SnippetFailure failure) {
            throw new SnippetFailure(failure.reason(), null, 0,
                    "The saved profile of this session is unavailable. Send the sequence from a current connection.");
        }
    }

    record SequenceLocation(ScopedInputSequences.Scope scope, SequenceOverlay overlay, String label,
                                    BooleanSupplier current) {
        List<ScopedInputSequences.Entry> entries(ConfigurationTree tree) {
            return overlay == null ? tree.inputSequenceCatalog().entries(scope)
                    : tree.overlay(overlay.sourceId(), overlay.serverKey()).map(VirtualServerOverlay::sequenceEntries).orElse(List.of());
        }

        ConfigurationTree withEntries(ConfigurationTree tree, List<ScopedInputSequences.Entry> entries) {
            if (overlay == null) return tree.withInputSequenceCatalog(tree.inputSequenceCatalog().with(scope, entries));
            var empty = VirtualServerOverlay.empty(overlay.sourceId(), overlay.serverKey());
            var updated = tree.overlay(overlay.sourceId(), overlay.serverKey()).orElse(empty).withSequenceEntries(entries);
            var overlays = new ArrayList<>(tree.virtualServerOverlays());
            overlays.removeIf(previous -> overlayMatches(previous, overlay.sourceId(), overlay.serverKey()));
            if (!updated.equals(empty)) overlays.add(updated);
            return tree.withVirtualServerOverlays(overlays);
        }
    }

    static SequenceLocation applicationSequenceLocation() {
        return new SequenceLocation(ScopedInputSequences.Scope.application(), null, "Application", () -> true);
    }

    SequenceLocation tagSequenceLocation(String id) {
        var tag = access.settings().configurationTree().organization().tags().stream().filter(item -> item.id().equals(id)).findFirst();
        return new SequenceLocation(ScopedInputSequences.Scope.tag(id), null,
                "Tag · " + tag.map(cz.auderis.audatty.settings.TagDefinition::label).orElse(id),
                () -> access.settings().configurationTree().organization().tags().stream().anyMatch(item -> item.id().equals(id)));
    }

    SequenceLocation connectionSequenceLocation(ServerNode server) {
        var key = access.key(server);
        var scope = ScopedInputSequences.Scope.connection(new EffectiveConnectionExplanation.ProfileIdentity(key.sourceId(), key.nodeId()));
        var overlay = server.importedHost() == null ? null : new SequenceOverlay(key.sourceId(), server.importedHost().pattern());
        return new SequenceLocation(scope, overlay, "Connection · " + server.profile().name(), () -> access.editable(server));
    }

    private Optional<DefaultMutableTreeNode> sequenceProfile(ActiveSessionNode session) {
        return Optional.ofNullable(session.sequenceProfile()).flatMap(access::uniqueProfileRow);
    }

    List<InputSequenceDialog.Choice> effectiveSequences(ActiveSessionNode session) {
        var tree = access.settings().configurationTree();
        var organization = tree.organization();
        var row = sequenceProfile(session).orElse(null);
        if (row == null) return tree.inputSequenceCatalog().entries(ScopedInputSequences.Scope.application()).stream()
                .map(entry -> new InputSequenceDialog.Choice(new ScopedInputSequences.Effective(
                        ScopedInputSequences.Scope.application(), entry), "Application")).toList();
        var server = (ServerNode) row.getUserObject();
        var source = session.sequenceProfile().sourceId();
        var identity = new EffectiveConnectionExplanation.ProfileIdentity(source, session.sequenceProfile().nodeId());
        var labels = new HashMap<ScopedInputSequences.Scope, String>();
        labels.put(ScopedInputSequences.Scope.application(), "Application");
        var connection = connectionSequenceLocation(server);
        labels.put(connection.scope(), connection.label());
        var groups = new ArrayList<GroupIdentity>();
        for (var element : row.getPath()) {
            if (((DefaultMutableTreeNode) element).getUserObject() instanceof GroupNode group) {
                var id = new GroupIdentity(source, group.id());
                groups.add(id);
                labels.put(ScopedInputSequences.Scope.group(id), "Group · " + group.name());
            }
        }
        organization.tags().forEach(tag -> labels.put(ScopedInputSequences.Scope.tag(tag.id()), "Tag · " + tag.label()));
        return tree.inputSequenceCatalog().resolve(identity, groups, organization,
                        connection.overlay() == null ? null : connection.entries(tree)).stream()
                .map(value -> new InputSequenceDialog.Choice(value, labels.getOrDefault(value.scope(), value.scope().id())))
                .toList();
    }

    private void setSequenceValue(JFrame frame, ActiveSessionNode session, InputSequenceDialog.Choice choice, BooleanSupplier current) {
        var scope = choice.effective().scope();
        var location = switch (scope.kind()) {
            case APPLICATION -> applicationSequenceLocation();
            case TAG -> tagSequenceLocation(scope.id());
            case CONNECTION -> sequenceProfile(session).map(row -> connectionSequenceLocation((ServerNode) row.getUserObject()))
                    .filter(candidate -> candidate.scope().equals(scope)).orElse(null);
            case GROUP -> {
                var id = new GroupIdentity(scope.source(), scope.id());
                yield new SequenceLocation(scope, null, choice.origin(), () -> access.groupExists(id));
            }
        };
        if (location == null || !location.current().getAsBoolean()) {
            access.problem(inputSequenceDialog, "Set sequence value", "INPUT_SEQUENCE_SCOPE_UNAVAILABLE",
                    "The owning configuration is unavailable. Choose a current input sequence.");
            return;
        }
        InputSequenceCatalogEditor.setValue(inputSequenceDialog, sequenceAccess(frame, location, current),
                access.vault(), choice.entry());
    }

    InputSequenceCatalogEditor createSequenceEditor(JFrame frame, SequenceLocation location) {
        var catalog = new InputSequenceCatalogEditor(location.label(), sequenceAccess(frame, location, () -> true), access.vault());
        catalog.setFixedWidthFont(access.font());
        return catalog;
    }

    InputSequenceCatalogEditor.Access sequenceAccess(JFrame frame, SequenceLocation location, BooleanSupplier reviewed) {
        return sequenceAccess(frame, location, reviewed, () -> {});
    }

    InputSequenceCatalogEditor.Access sequenceAccess(JFrame frame, SequenceLocation location, BooleanSupplier reviewed,
                                                              Runnable onSaved) {
        return new InputSequenceCatalogEditor.Access() {
            @Override public List<ScopedInputSequences.Entry> entries() {
                return location.entries(access.settings().configurationTree());
            }

            @Override public boolean references(String vaultId) {
                return access.references(vaultId);
            }

            @Override public long referenceCount(String vaultId) {
                return access.settings().configurationTree().sequenceReferenceCount(vaultId);
            }

            @Override
            public boolean canSave(Component owner, List<ScopedInputSequences.Entry> baseline) {
                if (!location.current().getAsBoolean() || !reviewed.getAsBoolean() || !entries().equals(baseline)) {
                    access.problem(owner, "Save input sequences", "INPUT_SEQUENCE_SCOPE_CHANGED",
                            "This sequence or scope changed. Review the current catalog before saving.");
                    return false;
                }
                return access.acceptsSessions() && access.writable(owner);
            }

            @Override
            public boolean save(Component owner, List<ScopedInputSequences.Entry> baseline, List<ScopedInputSequences.Entry> candidate) {
                if (!canSave(owner, baseline)) return false;
                var base = access.settings();
                return access.commit(frame, owner, base, location.withEntries(base.configurationTree(), candidate), onSaved);
            }
        };
    }

}
