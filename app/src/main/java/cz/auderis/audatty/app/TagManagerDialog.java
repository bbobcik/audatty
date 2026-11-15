package cz.auderis.audatty.app;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.TagDefinition;
import net.miginfocom.swing.MigLayout;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.Component;
import java.awt.Dimension;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/** Browses the personal tag tree and edits the selected tag without leaving the manager. */
final class TagManagerDialog {
    private TagManagerDialog() {}

    static void show(Component owner, Supplier<OrganizationSettings> current,
                     BiFunction<Component, TagDefinition, String> edit, BiConsumer<Component, TagDefinition> parent,
                     BiConsumer<Component, TagDefinition> delete, BiConsumer<Component, TagDefinition> sequences) {
        var root = new DefaultMutableTreeNode();
        var model = new DefaultTreeModel(root);
        var tree = new JTree(model);
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);
        tree.getAccessibleContext().setAccessibleName("Tag hierarchy");
        var renderer = new DefaultTreeCellRenderer() {
            @Override
            public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded,
                                                          boolean leaf, int row, boolean focus) {
                super.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, focus);
                if (value instanceof DefaultMutableTreeNode node && node.getUserObject() instanceof Row entry) {
                    setIcon(entry.swatch());
                }
                return this;
            }
        };
        renderer.putClientProperty("html.disable", true);
        tree.setCellRenderer(renderer);

        var details = new JPanel(new MigLayout("insets 12, fillx", "[][grow,fill]", ""));
        var name = valueLabel();
        var color = valueLabel();
        var parentLabel = valueLabel();
        var assignments = valueLabel();
        details.add(new JLabel("Name"));
        details.add(name, "wmin 0, wrap");
        details.add(new JLabel("Color"));
        details.add(color, "wrap");
        details.add(new JLabel("Parent"));
        details.add(parentLabel, "wmin 0, wrap");
        details.add(new JLabel("Direct assignments"));
        details.add(assignments, "wrap");
        var editButton = new JButton("Edit Properties…");
        var parentButton = new JButton("Change Parent…");
        var deleteButton = new JButton("Delete Tag…");
        var sequenceButton = new JButton("Input Sequences…");
        details.add(editButton, "span, split 2");
        details.add(parentButton, "wrap");
        details.add(sequenceButton, "span, wrap");
        details.add(deleteButton, "span, wrap");

        var split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, new JScrollPane(tree), details);
        split.setDividerLocation(230);
        split.setResizeWeight(0.4);
        var panel = new JPanel(new MigLayout("insets 0, fill", "[grow,fill]", "[][grow,fill]"));
        var addButton = new JButton("New Tag…");
        panel.add(addButton, "left, w pref!, wrap");
        panel.add(split);
        panel.setPreferredSize(new Dimension(630, 390));

        Map<String, DefaultMutableTreeNode> nodes = new LinkedHashMap<>();
        tree.addTreeSelectionListener(event -> {
            TagDefinition tag = selected(tree);
            editButton.setEnabled(tag != null);
            parentButton.setEnabled(tag != null);
            deleteButton.setEnabled(tag != null);
            sequenceButton.setEnabled(tag != null);
            name.setText(tag == null ? (root.getChildCount() == 0 ? "No tags" : "Select a tag") : tag.label());
            color.setText(tag == null ? "" : tag.color() == null ? "Default" : tag.color());
            var organization = current.get();
            var parentNode = tag == null ? null : nodes.get(organization.views().tagParents().get(tag.id()));
            parentLabel.setText(tag == null ? "" : parentNode == null ? "Top level" : row(parentNode).tag().label());
            assignments.setText(tag == null ? "" :
                    organization.profileMemberships().stream().filter(member -> member.tagId().equals(tag.id())).count() + " profiles, "
                            + organization.groupMemberships().stream().filter(member -> member.tagId().equals(tag.id())).count() + " groups");
        });
        editButton.setEnabled(false);
        parentButton.setEnabled(false);
        deleteButton.setEnabled(false);
        sequenceButton.setEnabled(false);
        name.setText("No tags");

        addButton.addActionListener(event -> {
            var id = edit.apply(panel, null);
            if (id != null) rebuild(current.get(), tree, model, nodes, id);
        });
        editButton.addActionListener(event -> {
            var tag = selected(tree);
            if (tag != null) {
                var id = edit.apply(panel, tag);
                if (id != null) rebuild(current.get(), tree, model, nodes, id);
            }
        });
        parentButton.addActionListener(event -> {
            var tag = selected(tree);
            if (tag != null) {
                parent.accept(panel, tag);
                rebuild(current.get(), tree, model, nodes, tag.id());
            }
        });
        sequenceButton.addActionListener(event -> {
            var tag = selected(tree);
            if (tag != null) sequences.accept(panel, tag);
        });
        deleteButton.addActionListener(event -> {
            var tag = selected(tree);
            if (tag != null) {
                delete.accept(panel, tag);
                rebuild(current.get(), tree, model, nodes, tag.id());
                if (root.getChildCount() == 0) name.setText("No tags");
            }
        });
        rebuild(current.get(), tree, model, nodes, null);
        Object[] options = {"Close"};
        ResizableOptionPane.showOptionDialog(owner, panel, "Manage Connection Tags",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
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
