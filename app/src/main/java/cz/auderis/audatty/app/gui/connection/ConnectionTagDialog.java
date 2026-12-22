package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.GuiPalette;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.GroupIdentity;
import net.miginfocom.swing.MigLayout;

import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import java.awt.Component;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public final class ConnectionTagDialog {
    private ConnectionTagDialog() {}

    /**
     * The reviewed membership edit.
     * {@code add} and {@code remove} apply to the selected targets; {@code groups} additionally receive {@code ticked}.
     */
    public record Assignment(Set<String> add, Set<String> remove, Set<String> ticked, Set<GroupIdentity> groups) {}

    /**
     * How one tag is currently used by the selected targets.
     *
     * @param direct targets that carry the tag themselves
     * @param inherited targets that receive the tag from a parent group
     */
    public record Usage(int direct, int inherited) {}

    public static Assignment assignment(Component owner, String subject, List<TagDefinition> tags, int targetCount,
                                        Map<String, Usage> usage, Map<GroupIdentity, String> availableGroups) {
        if (tags.isEmpty()) {
            return null;
        }
        var form = new JPanel(new MigLayout("insets 0, fill, wrap 1, hidemode 3", "[grow,fill]", ""));
        form.add(plain("Tags of " + subject));
        form.add(plain("Tick a tag to assign it, untick it to remove it. Nothing changes until you save."));
        var rows = new JPanel(new MigLayout("insets 4, fillx", "[][][grow]", ""));
        var boxes = new LinkedHashMap<String, JCheckBox>();
        var touched = new HashSet<String>();
        for (var tag : tags.stream().sorted(Comparator.comparing(TagDefinition::label, String.CASE_INSENSITIVE_ORDER)).toList()) {
            var current = usage.getOrDefault(tag.id(), new Usage(0, 0));
            var box = new JCheckBox(tag.label(), current.direct() == targetCount);
            box.putClientProperty("html.disable", true);
            var status = plain(describe(current, targetCount));
            status.setForeground(GuiPalette.SECONDARY.on(rows));
            box.getAccessibleContext().setAccessibleDescription(status.getText());
            box.addActionListener(event -> {
                touched.add(tag.id());
                status.setText(box.isSelected() ? "Will be assigned" : "Will be removed");
                box.getAccessibleContext().setAccessibleDescription(status.getText());
            });
            boxes.put(tag.id(), box);
            rows.add(new JLabel(ConnectionTagChips.swatch(tag.color())));
            rows.add(box);
            rows.add(status, "wrap");
        }
        var scroll = new JScrollPane(rows);
        scroll.setPreferredSize(new Dimension(460, Math.min(260, rows.getPreferredSize().height + 6)));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        form.add(scroll, "grow, push");
        var groups = new JList<>(availableGroups.entrySet().stream().map(entry -> new GroupChoice(entry.getKey(), entry.getValue()))
                .toArray(GroupChoice[]::new));
        if (!availableGroups.isEmpty()) {
            groups.putClientProperty("html.disable", true);
            groups.setVisibleRowCount(4);
            groups.getAccessibleContext().setAccessibleName("Also give the ticked tags to groups");
            var label = new JLabel("Also give the ticked tags to these groups (optional)");
            label.setLabelFor(groups);
            form.add(label);
            form.add(new JScrollPane(groups));
        }
        Object[] options = {"Save Tags", "Cancel"};
        int choice = ResizableOptionPane.showOptionDialog(owner, HelpSurfaces.withHelp(form, "tags.edit"), "Edit Tags",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[0]);
        if (choice != 0) {
            return null;
        }
        var ticked = boxes.entrySet().stream().filter(entry -> entry.getValue().isSelected()).map(Map.Entry::getKey)
                .collect(Collectors.toUnmodifiableSet());
        var add = touched.stream().filter(ticked::contains).collect(Collectors.toUnmodifiableSet());
        var remove = touched.stream().filter(id -> !ticked.contains(id)).collect(Collectors.toUnmodifiableSet());
        var chosenGroups = groups.getSelectedValuesList().stream().map(GroupChoice::key).collect(Collectors.toUnmodifiableSet());
        boolean nothing = add.isEmpty() && remove.isEmpty() && (chosenGroups.isEmpty() || ticked.isEmpty());
        return nothing ? null : new Assignment(add, remove, ticked, chosenGroups);
    }

    private static String describe(Usage usage, int targetCount) {
        var parts = new ArrayList<String>();
        if (targetCount == 1) {
            if (usage.direct() > 0) parts.add("Assigned");
            if (usage.inherited() > 0) parts.add("Inherited from a group");
        } else {
            if (usage.direct() > 0) parts.add("Assigned to " + usage.direct() + " of " + targetCount);
            if (usage.inherited() > 0) parts.add("inherited by " + usage.inherited());
        }
        return String.join(" · ", parts);
    }

    private static JLabel plain(String text) {
        var label = new JLabel(text);
        label.putClientProperty("html.disable", true);
        return label;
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
        form.add(color, "growx, wrap");
        var platform = new TagPlatformFields(before == null ? null : before.platform(), before == null ? label : null);
        platform.addTo(form);
        while (true) {
            int choice = ResizableOptionPane.showConfirmDialog(owner, form, before == null ? "New Tag" : "Edit Tag",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (choice != JOptionPane.OK_OPTION) {
                return null;
            }
            var problem = platform.problem();
            if (problem.isEmpty()) {
                break;
            }
            ResizableOptionPane.showMessageDialog(owner, problem.get(), "Version Not Saved", JOptionPane.WARNING_MESSAGE);
        }
        String chosenColor = color.getSelectedIndex() == 0 ? null : (String) color.getSelectedItem();
        return before == null
                ? new TagDefinition(UUID.randomUUID().toString(), label.getText(), chosenColor, null, platform.value())
                : before.withPresentation(label.getText(), chosenColor).withPlatform(platform.value());
    }

    private record TagChoice(TagDefinition tag) {
        @Override public String toString() { return tag.label(); }
    }

    private record GroupChoice(GroupIdentity key, String path) {
        @Override public String toString() { return key.sourceId() + " / " + path; }
    }
}
