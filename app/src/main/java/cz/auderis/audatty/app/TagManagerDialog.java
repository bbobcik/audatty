package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.connection.ConnectionTagChips;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.TagDefinition;
import net.miginfocom.swing.MigLayout;

import javax.swing.AbstractAction;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTree;
import javax.swing.KeyStroke;
import javax.swing.WindowConstants;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import javax.swing.tree.TreeSelectionModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;

/** Browses the personal tag tree and edits the selected tag without leaving the manager. */
final class TagManagerDialog {
    private TagManagerDialog() {}

    static void show(Component owner, Supplier<OrganizationSettings> current,
                     Function<TagDefinition, java.util.List<String>> taggedNames,
                     BiFunction<Component, TagDefinition, String> edit, BiConsumer<Component, TagDefinition> parent,
                     BiConsumer<Component, TagDefinition> delete, Function<TagDefinition, InputSequenceCatalogEditor> sequences,
                     Function<TagDefinition, JComponent> notifications, Function<TagDefinition, JComponent> variables) {
        var root = new DefaultMutableTreeNode();
        var model = new DefaultTreeModel(root);
        var tree = new JTree(model);
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.getSelectionModel().setSelectionMode(TreeSelectionModel.SINGLE_TREE_SELECTION);
        tree.getAccessibleContext().setAccessibleName("Tag hierarchy");
        var renderer = new DefaultTreeCellRenderer() {
            @Override
            public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded,
                                                          boolean leaf, int row, boolean focus) {
                super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, focus);
                if (value instanceof DefaultMutableTreeNode node && node.getUserObject() instanceof Row entry) {
                    setIcon(entry.swatch());
                    int uses = taggedNames.apply(entry.tag()).size();
                    setText(uses == 0 ? entry.tag().label() : entry.tag().label() + " (" + uses + ")");
                }
                return this;
            }
        };
        renderer.putClientProperty("html.disable", true);
        tree.setCellRenderer(renderer);

        var details = new JPanel(cz.auderis.audatty.app.gui.GuiLayouts.settingsForm());
        var name = valueLabel();
        var color = valueLabel();
        var parentLabel = valueLabel();
        var assignments = new javax.swing.JList<String>();
        assignments.getAccessibleContext().setAccessibleName("Tagged connections and groups");
        assignments.setVisibleRowCount(6);
        var assignmentRenderer = new javax.swing.DefaultListCellRenderer();
        assignmentRenderer.putClientProperty("html.disable", true);
        assignments.setCellRenderer(assignmentRenderer);
        details.add(new JLabel("Name"));
        details.add(name, "wmin 0, wrap");
        details.add(new JLabel("Color"));
        details.add(color, "wrap");
        details.add(new JLabel("Nested under"));
        details.add(parentLabel, "wmin 0, wrap");
        var editButton = new JButton("Rename or Recolor…");
        var parentButton = new JButton("Nest Under…");
        var deleteButton = new JButton("Delete Tag…");
        details.add(editButton, "span, split 3");
        details.add(parentButton);
        details.add(deleteButton, "wrap");
        details.add(new JLabel("Tagged"), "span, wrap");
        details.add(new JScrollPane(assignments), "span, growx, wmin 0, wrap");
        details.add(new JLabel("To tag something, select it in Connections and then use"), "span, wmin 0, wrap 0");
        details.add(new JLabel("Connections → Tags → Edit Selected Tags."), "span, wmin 0");

        var tabs = new JTabbedPane();
        var sequencePane = new JPanel(new BorderLayout());
        var notificationPane = new JPanel(new BorderLayout());
        var variablesPane = new JPanel(new BorderLayout());
        var properties = cz.auderis.audatty.app.gui.SettingsTabs.scrollForm(details);
        tabs.addTab("Properties", properties);
        tabs.addTab("Input Sequences", sequencePane);
        tabs.addTab("Notifications", notificationPane);
        tabs.addTab("Snippet Variables", variablesPane);
        tabs.setEnabledAt(1, false);
        tabs.setEnabledAt(2, false);
        tabs.setEnabledAt(3, false);
        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(tree), tabs);
        split.setDividerLocation(190);
        split.setResizeWeight(0.25);
        var panel = new JPanel(new MigLayout("insets 0, fill", "[grow,fill]", "[][grow,fill]"));
        var addButton = new JButton("New Tag…");
        panel.add(addButton, "left, w pref!, wrap");
        panel.add(split);
        panel.add(new JLabel("Tags label connections and groups for filtering, and can carry settings shared by everything tagged."),
                "newline, wmin 0");
        panel.setPreferredSize(new Dimension(700, 460));

        Map<String, DefaultMutableTreeNode> nodes = new LinkedHashMap<>();
        var catalog = new AtomicReference<InputSequenceCatalogEditor>();
        var checkingSelection = new AtomicBoolean();
        tree.addTreeSelectionListener(event -> {
            if (!checkingSelection.compareAndSet(false, true)) return;
            try {
                if (!canLeave(catalog.get())) {
                    tree.setSelectionPath(event.getOldLeadSelectionPath());
                    tabs.setSelectedComponent(sequencePane);
                    return;
                }
            } finally {
                checkingSelection.set(false);
            }
            TagDefinition tag = selected(tree);
            editButton.setEnabled(tag != null);
            parentButton.setEnabled(tag != null);
            deleteButton.setEnabled(tag != null);
            sequencePane.removeAll();
            notificationPane.removeAll();
            variablesPane.removeAll();
            if (tag == null) {
                catalog.set(null);
                tabs.setSelectedComponent(properties);
            } else {
                catalog.set(sequences.apply(tag));
                sequencePane.add(scopeHint("Input sequences offered on connections that have this tag."), BorderLayout.NORTH);
                sequencePane.add(catalog.get(), BorderLayout.CENTER);
                var scroll = cz.auderis.audatty.app.gui.SettingsTabs.scrollForm(notifications.apply(tag));
                notificationPane.add(scopeHint("Notification settings for connections that have this tag."), BorderLayout.NORTH);
                notificationPane.add(scroll, BorderLayout.CENTER);
                variablesPane.add(scopeHint("Snippet variable values for connections that have this tag."), BorderLayout.NORTH);
                variablesPane.add(variables.apply(tag), BorderLayout.CENTER);
            }
            tabs.setEnabledAt(1, tag != null);
            tabs.setEnabledAt(2, tag != null);
            tabs.setEnabledAt(3, tag != null);
            sequencePane.revalidate();
            sequencePane.repaint();
            notificationPane.revalidate();
            notificationPane.repaint();
            variablesPane.revalidate();
            variablesPane.repaint();
            name.setText(tag == null ? (root.getChildCount() == 0 ? "No tags" : "Select a tag") : tag.label());
            color.setText(tag == null ? "" : tag.color() == null ? "Default" : tag.color());
            var organization = current.get();
            var parentNode = tag == null ? null : nodes.get(organization.views().tagParents().get(tag.id()));
            parentLabel.setText(tag == null ? "" : parentNode == null ? "Top level" : row(parentNode).tag().label());
            var tagged = tag == null ? java.util.List.<String>of() : taggedNames.apply(tag);
            assignments.setListData((tag != null && tagged.isEmpty() ? java.util.List.of("Nothing yet") : tagged)
                    .toArray(String[]::new));
        });
        editButton.setEnabled(false);
        parentButton.setEnabled(false);
        deleteButton.setEnabled(false);
        name.setText("No tags");

        addButton.addActionListener(event -> {
            if (!canLeave(catalog.get())) return;
            var id = edit.apply(panel, null);
            if (id != null) rebuild(current.get(), tree, model, nodes, id);
        });
        editButton.addActionListener(event -> {
            var tag = selected(tree);
            if (tag != null && canLeave(catalog.get())) {
                var id = edit.apply(panel, tag);
                if (id != null) rebuild(current.get(), tree, model, nodes, id);
            }
        });
        parentButton.addActionListener(event -> {
            var tag = selected(tree);
            if (tag != null && canLeave(catalog.get())) {
                parent.accept(panel, tag);
                rebuild(current.get(), tree, model, nodes, tag.id());
            }
        });
        deleteButton.addActionListener(event -> {
            var tag = selected(tree);
            if (tag != null && canLeave(catalog.get())) {
                delete.accept(panel, tag);
                rebuild(current.get(), tree, model, nodes, tag.id());
                if (root.getChildCount() == 0) name.setText("No tags");
            }
        });
        rebuild(current.get(), tree, model, nodes, null);
        var close = new JButton("Close");
        var pane = new JOptionPane(HelpSurfaces.withHelp(panel, "tags.manage"), JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION, null,
                new Object[]{close}, close);
        var dialog = ResizableOptionPane.createDialog(pane, owner, "Manage Connection Tags");
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        Runnable closeManager = () -> {
            if (canLeave(catalog.get())) dialog.dispose();
            else tabs.setSelectedComponent(sequencePane);
        };
        close.addActionListener(event -> closeManager.run());
        pane.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "closeTagManager");
        pane.getActionMap().put("closeTagManager", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                closeManager.run();
            }
        });
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                closeManager.run();
            }
        });
        try {
            dialog.setVisible(true);
        } finally {
            if (catalog.get() != null) catalog.get().discardDraft();
            dialog.dispose();
        }
    }

    private static boolean canLeave(InputSequenceCatalogEditor catalog) {
        return catalog == null || catalog.canLeave();
    }

    private static void rebuild(OrganizationSettings organization, JTree tree, DefaultTreeModel model,
                                Map<String, DefaultMutableTreeNode> nodes, String selected) {
        var root = (DefaultMutableTreeNode) model.getRoot();
        tree.clearSelection();
        root.removeAllChildren();
        nodes.clear();
        organization.tags().stream().sorted(Comparator.comparing(TagDefinition::label, String.CASE_INSENSITIVE_ORDER))
                .forEach(tag -> nodes.put(tag.id(), new DefaultMutableTreeNode(new Row(tag))));
        var parents = organization.views().tagParents();
        nodes.forEach((id, node) -> {
            var parent = nodes.get(parents.get(id));
            (parent == null || cyclic(id, parents) ? root : parent).add(node);
        });
        model.reload();
        for (int index = 0; index < tree.getRowCount(); index++) tree.expandRow(index);
        var target = nodes.get(selected);
        if (target == null && root.getChildCount() > 0) target = (DefaultMutableTreeNode) root.getFirstChild();
        if (target != null) {
            var path = new TreePath(target.getPath());
            tree.setSelectionPath(path);
            tree.scrollPathToVisible(path);
        }
    }

    private static boolean cyclic(String id, Map<String, String> parents) {
        var seen = new HashSet<String>();
        for (String node = id; node != null; node = parents.get(node)) {
            if (!seen.add(node)) return true;
        }
        return false;
    }

    private static JLabel scopeHint(String text) {
        var label = new JLabel(text);
        label.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 8, 4, 8));
        label.setMinimumSize(new Dimension(0, 0));
        return label;
    }

    private static JLabel valueLabel() {
        var label = new JLabel();
        label.putClientProperty("html.disable", true);
        return label;
    }

    private static TagDefinition selected(JTree tree) {
        return tree.getLastSelectedPathComponent() instanceof DefaultMutableTreeNode node && node.getUserObject() instanceof Row row
                ? row.tag() : null;
    }

    private static Row row(DefaultMutableTreeNode node) { return (Row) node.getUserObject(); }

    private record Row(TagDefinition tag, javax.swing.Icon swatch) {
        Row(TagDefinition tag) { this(tag, ConnectionTagChips.swatch(tag.color())); }
        @Override public String toString() { return tag.label(); }
    }
}
