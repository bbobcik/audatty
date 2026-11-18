package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.GroupIdentity;
import net.miginfocom.swing.MigLayout;

import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class ConnectionTagDialog {
    private ConnectionTagDialog() {}

    public record Assignment(String tagId, boolean assign, Set<GroupIdentity> groups) {}

    public static Assignment assignment(Component owner, List<TagDefinition> tags, int targetCount,
                                 Map<GroupIdentity, String> availableGroups) {
        if (tags.isEmpty()) {
            return null;
        }
        var choices = new JComboBox<>(tags.stream().map(TagChoice::new).toArray(TagChoice[]::new));
        var tagLabel = new JLabel("Tag");
        tagLabel.setLabelFor(choices);
        var form = new JPanel(new MigLayout("insets 0, fillx", "[][grow]", ""));
        form.add(new JLabel("Selected targets: " + targetCount), "span, wrap");
        form.add(tagLabel);
        form.add(choices, "growx, wrap");
        var groups = new JList<>(availableGroups.entrySet().stream().map(entry -> new GroupChoice(entry.getKey(), entry.getValue()))
                .toArray(GroupChoice[]::new));
        if (!availableGroups.isEmpty()) {
            groups.putClientProperty("html.disable", true);
            groups.setVisibleRowCount(4);
            groups.getAccessibleContext().setAccessibleName("Also apply to groups");
            var label = new JLabel("Also apply to groups");
            label.setLabelFor(groups);
            form.add(label, "top");
            form.add(new JScrollPane(groups), "growx");
        }
        Object[] options = {"Assign", "Remove", "Cancel"};
        int choice = ResizableOptionPane.showOptionDialog(owner, form, "Edit Tags",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
        return choice == 0 || choice == 1
                ? new Assignment(((TagChoice) choices.getSelectedItem()).tag().id(), choice == 0,
                        groups.getSelectedValuesList().stream().map(GroupChoice::key)
                                .collect(java.util.stream.Collectors.toUnmodifiableSet())) : null;
    }

    static TagDefinition select(Component owner, List<TagDefinition> tags, String title) {
        if (tags.isEmpty()) {
            return null;
        }
        TagChoice[] choices = tags.stream().map(TagChoice::new).toArray(TagChoice[]::new);
        var selected = (TagChoice) ResizableOptionPane.showInputDialog(owner, "Select a tag.", title,
                JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]);
        return selected == null ? null : selected.tag();
    }

    public static TagDefinition edit(Component owner, TagDefinition before) {
        var label = new JTextField(before == null ? "" : before.label(), 25);
        var colors = new ArrayList<>(TagDefinition.COLORS);
        colors.addFirst("Default");
        var color = new JComboBox<>(colors.toArray(String[]::new));
        if (before != null && before.color() != null) {
            color.setSelectedItem(before.color());
        }
        var labelCaption = new JLabel("Name");
        labelCaption.setLabelFor(label);
        var colorCaption = new JLabel("Color");
        colorCaption.setLabelFor(color);
        var form = new JPanel(new MigLayout("insets 0, fillx", "[][grow]", ""));
        form.add(labelCaption);
        form.add(label, "growx, wrap");
        form.add(colorCaption);
        form.add(color, "growx");
        int choice = ResizableOptionPane.showConfirmDialog(owner, form, before == null ? "New Tag" : "Edit Tag",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) {
            return null;
        }
        return new TagDefinition(before == null ? UUID.randomUUID().toString() : before.id(),
                label.getText(), color.getSelectedIndex() == 0 ? null : (String) color.getSelectedItem(),
                before == null ? null : before.notifications());
    }

    private record TagChoice(TagDefinition tag) {
        @Override public String toString() { return tag.label(); }
    }

    private record GroupChoice(GroupIdentity key, String path) {
        @Override public String toString() { return key.sourceId() + " / " + path; }
    }
}
