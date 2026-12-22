package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.diagnostics.OperationDiagnostics;
import cz.auderis.audatty.app.gui.connection.*;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.app.gui.session.ActiveSessionNode;
import cz.auderis.audatty.settings.*;
import org.slf4j.Logger;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import java.awt.Component;
import java.awt.Window;
import java.nio.file.Path;
import java.util.*;

/** Owns file inventory refresh, admission, and preservation of live session rows. */
final class FileInventoryDesktop {
    static final String SOURCE_ID = "file-inventory";
    private static final String EXPORT_CHOICE = "Export Profiles…";
    interface Desktop {
        ApplicationSettings settings();
        boolean acceptsSessions();
        boolean commit(JFrame frame, Component owner, ApplicationSettings base, ConfigurationTree tree, Runnable publish);
        Optional<DefaultMutableTreeNode> selected();
        String selectedKey();
        DefaultMutableTreeNode root();
        DefaultTreeModel treeModel();
        DefaultMutableTreeNode sessionNode(ActiveSessionNode session);
        DefaultMutableTreeNode find(ConnectionNodeKey key);
        void reveal(DefaultMutableTreeNode node);
        boolean hasSelectedSession();
        void showSelected(JFrame frame);
        void problem(Component owner, String operation, String reason, String recovery);
    }
    private final Desktop desktop;
    private final Logger log;
    private final FileInventorySources fileSources = new FileInventorySources(ApplicationPaths.audattyHome().resolve("inventory-cache"));
    private DefaultMutableTreeNode fileInventoryNode;

    FileInventoryDesktop(Desktop desktop, Logger log) {
        this.desktop = desktop;
        this.log = log;
    }
    FileInventorySources.View current(String id, Path path) { return fileSources.current(id, path); }
    boolean admits(String id, Path path, long generation) { return fileSources.admits(id, path, generation); }

    Optional<ConfigurationSourceSettings> configured() {
        var declarations = desktop.settings().configurationTree().sources().stream()
                .filter(source -> source.type() == ConfigurationSourceType.FILE_INVENTORY && source.enabled()).limit(2).toList();
        if (declarations.size() != 1) {
            if (declarations.size() > 1) {
                OperationDiagnostics.report(log, "File inventory", "MULTIPLE_FILE_INVENTORIES",
                        "Choose one file in Connections > File Inventory to replace the duplicate declarations.");
            }
            return Optional.empty();
        }
        var source = declarations.getFirst();
        try {
            if (Path.of(source.location()).isAbsolute() && SOURCE_ID.equals(source.id())) {
                return Optional.of(source);
            }
        } catch (java.nio.file.InvalidPathException ignored) {
            // The operator can recover by choosing a new file.
        }
        OperationDiagnostics.report(log, "File inventory", "INVALID_FILE_INVENTORY_LOCATION",
                "Choose a readable file in Connections > File Inventory.");
        return Optional.empty();
    }

    void show(JFrame frame) {
        var active = configured();
        var details = active.map(source -> FileInventoryPanel.details(fileSources.current(source.id(), Path.of(source.location()))))
                .orElseGet(() -> new javax.swing.JTextArea("Choose a read-only Audatty inventory JSON file.", 4, 44));
        details.setEditable(false);
        Object[] choices = active.isPresent()
                ? new Object[] {"Refresh", "Choose File…", "Disable", EXPORT_CHOICE, "Close"}
                : new Object[] {"Choose File…", EXPORT_CHOICE, "Close"};
        int answer = ResizableOptionPane.showOptionDialog(frame, HelpSurfaces.withHelp(new javax.swing.JScrollPane(details), "connection.file-inventory"), "File Inventory",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]);
        if (answer < 0 || answer == choices.length - 1) {
            return;
        }
        if (EXPORT_CHOICE.equals(choices[answer])) {
            export(frame);
            return;
        }
        if (active.isPresent() && answer == 0) {
            refresh(frame, active.get());
            return;
        }
        var base = desktop.settings();
        var tree = base.configurationTree();
        var sources = new ArrayList<>(tree.sources().stream()
                .filter(source -> source.type() != ConfigurationSourceType.FILE_INVENTORY).toList());
        if (active.isPresent() && answer == 2) {
            var source = active.get();
            sources.add(new ConfigurationSourceSettings(source.id(), source.name(), source.type(), false, null, source.location()));
            desktop.commit(frame, frame, base, tree.withSources(sources), () -> {
                fileSources.deactivate();
                preserveFileInventorySessions(fileInventoryNode);
                removeFileInventoryNode();
            });
            return;
        }
        choose(frame);
    }

    private void export(JFrame frame) {
        var root = desktop.settings().configurationTree().internalRootGroup();
        InventoryExportDialog.show(frame, root, selectedProfileIds(root), id -> InventoryFacet.Environment.valueOf(
                LocalEnvironmentSettings.read(ConnectionNodeKey.server("internal", id).externalForm()).name()));
    }

    /** The saved profiles that the tree selection stands for, so that the export starts with them ticked. */
    private Set<String> selectedProfileIds(ConnectionGroup root) {
        for (var node = desktop.selected().orElse(null); node != null; node = (DefaultMutableTreeNode) node.getParent()) {
            if (node.getUserObject() instanceof ServerNode server) {
                return server.persisted() && "internal".equals(server.sourceId()) ? Set.of(server.profile().id()) : Set.of();
            }
            if (node.getUserObject() instanceof GroupNode group) {
                return group.persisted() && group.sourceType() == ConfigurationSourceType.INTERNAL
                        ? ProfileChecklist.profileIdsUnder(root, group.id()) : Set.of();
            }
        }
        return Set.of();
    }

    void choose(JFrame frame) {
        var base = desktop.settings();
        var tree = base.configurationTree();
        var configuredLocation = tree.sources().stream().filter(source -> source.type() == ConfigurationSourceType.FILE_INVENTORY)
                .map(ConfigurationSourceSettings::location).filter(location -> !location.isBlank()).findFirst().orElse("");
        FileInventoryPanel.chooseFile(frame, configuredLocation, (dialog, path) -> {
            var declaration = new ConfigurationSourceSettings(SOURCE_ID, "File inventory",
                    ConfigurationSourceType.FILE_INVENTORY, true, null, path.toString());
            var sources = new ArrayList<>(tree.sources().stream()
                    .filter(source -> source.type() != ConfigurationSourceType.FILE_INVENTORY).toList());
            sources.add(declaration);
            return desktop.commit(frame, dialog, base, tree.withSources(sources),
                    () -> refresh(frame, declaration));
        });
    }

    void refresh(JFrame frame, ConfigurationSourceSettings source) {
        if (!desktop.acceptsSessions() || configured().filter(source::equals).isEmpty()) {
            return;
        }
        Path path = Path.of(source.location());
        var refreshing = fileSources.refresh(source.id(), path, view -> {
            if (desktop.acceptsSessions() && configured().filter(source::equals).isPresent()) {
                showFileInventorySnapshot(frame, source, path, view);
            }
        });
        showFileInventorySnapshot(frame, source, path, refreshing);
    }

    private void showFileInventorySnapshot(JFrame frame, ConfigurationSourceSettings source, Path path, FileInventorySources.View view) {
        var selected = desktop.selected().orElse(null);
        boolean selectedSource = selected != null && fileInventoryNode != null && fileInventoryNode.isNodeDescendant(selected);
        String selection = selectedSource ? desktop.selectedKey() : null;
        var openSessions = new LinkedHashMap<cz.auderis.audatty.settings.inventory.FileInventoryProfile, DefaultMutableTreeNode>();
        var detached = new ArrayList<DefaultMutableTreeNode>();
        if (fileInventoryNode != null) {
            var children = java.util.Collections.list(fileInventoryNode.children());
            for (var item : children) {
                var server = (DefaultMutableTreeNode) item;
                if (server.getChildCount() > 0 && server.getUserObject() instanceof ServerNode prior
                        && prior.inventoryTarget() != null && prior.inventoryTarget().path().equals(path)) {
                    openSessions.put(prior.inventoryTarget().sourceProfile(), server);
                } else if (server.getChildCount() > 0) {
                    detached.add(server);
                }
            }
        }
        removeFileInventoryNode();
        var sourceGroup = new GroupNode(source.id(), source.name(), InheritableTerminalPreferences.empty(),
                InheritableAuthenticationSettings.empty(), source.type(), false);
        sourceGroup.sourceStatus(view.sourceFailure().map(cz.auderis.audatty.settings.inventory.FileInventoryException::getMessage)
                .orElse(view.state().toString()));
        var group = new DefaultMutableTreeNode(sourceGroup);
        view.snapshot().ifPresent(snapshot -> {
            for (var row : snapshot.profiles()) {
                String account = row.account().isBlank() ? System.getProperty("user.name", "") : row.account();
                var profile = new SavedServerProfile(row.id(), row.name(), row.host(), row.port(), account,
                        SavedServerAuthentication.PASSWORD, "", "", InheritableTerminalPreferences.empty());
                var freshNode = new DefaultMutableTreeNode(new ServerNode(profile, source.id(),
                        new ServerNode.FileInventoryTarget(path, view.generation(), row, view.state())));
                var prior = openSessions.remove(row);
                if (prior != null) {
                    java.util.Collections.list(prior.children()).forEach(child -> freshNode.add((DefaultMutableTreeNode) child));
                }
                group.add(freshNode);
            }
        });
        detached.addAll(openSessions.values());
        detached.forEach(this::preserveFileInventorySessions);
        fileInventoryNode = group;
        desktop.treeModel().insertNodeInto(group, desktop.root(), desktop.root().getChildCount());
        if (selection != null) {
            var restored = selected != null && selected.getUserObject() instanceof ActiveSessionNode session
                    ? desktop.sessionNode(session) : desktop.find(ConnectionNodeKey.parse(selection));
            desktop.reveal(restored != null ? restored : group);
            if (!desktop.hasSelectedSession()) desktop.showSelected(frame);
        }
    }

    private void removeFileInventoryNode() {
        if (fileInventoryNode != null && fileInventoryNode.getParent() != null) {
            desktop.treeModel().removeNodeFromParent(fileInventoryNode);
        }
        fileInventoryNode = null;
    }

    private void preserveFileInventorySessions(DefaultMutableTreeNode branch) {
        if (branch == null) {
            return;
        }
        var active = java.util.Collections.list(branch.depthFirstEnumeration()).stream()
                .map(DefaultMutableTreeNode.class::cast)
                .filter(node -> node.getUserObject() instanceof ActiveSessionNode).toList();
        for (var node : active) {
            node.removeFromParent();
            desktop.treeModel().insertNodeInto(node, desktop.root(), desktop.root().getChildCount());
        }
    }

    boolean current(ServerNode server) {
        var target = server.inventoryTarget();
        return target == null || fileSources.admits(server.sourceId(), target.path(), target.generation());
    }

    Optional<String> openBlocker(String sourceId) {
        if (!SOURCE_ID.equals(sourceId)) return Optional.empty();
        boolean current = configured().filter(source -> source.id().equals(sourceId))
                .map(source -> fileSources.current(source.id(), Path.of(source.location())).state() == FileInventorySources.State.FRESH)
                .orElse(false);
        return current ? Optional.empty() : Optional.of("Refresh the inventory before connecting.");
    }

    boolean admit(Window frame, ServerNode server) {
        if (current(server)) {
            return true;
        }
        desktop.problem(frame, "Open file inventory profile", "INVENTORY_NOT_CURRENT",
                "The file inventory profile is unavailable or stale. Refresh the source and select the profile again.");
        return false;
    }
}
