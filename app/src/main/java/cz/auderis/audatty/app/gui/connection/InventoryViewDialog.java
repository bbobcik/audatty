package cz.auderis.audatty.app.gui.connection;

import cz.auderis.audatty.app.gui.HelpSurfaces;
import cz.auderis.audatty.app.gui.dialog.ResizableOptionPane;
import cz.auderis.audatty.settings.GroupIdentity;
import cz.auderis.audatty.settings.InventoryFacet;
import cz.auderis.audatty.settings.InventoryFacets;
import cz.auderis.audatty.settings.InventoryQuery;
import cz.auderis.audatty.settings.NamedTagPredicate;
import cz.auderis.audatty.settings.OrganizationSettings;
import cz.auderis.audatty.settings.SavedInventoryView;
import cz.auderis.audatty.settings.TagDefinition;
import cz.auderis.audatty.settings.ViewOrganization;
import net.miginfocom.swing.MigLayout;

import javax.swing.AbstractAction;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.ListSelectionModel;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Edits structured finder criteria and selects saved views. */
public final class InventoryViewDialog {
    private InventoryViewDialog() { }

    public static InventoryQuery edit(Component owner, InventoryQuery initial, OrganizationSettings organization,
                               ViewOrganization views, Set<String> sourceIds, Map<GroupIdentity, String> groups) {
        var tags = new Choices<>("Tag", labels(organization.tags(), TagDefinition::id, TagDefinition::label),
                initial.includedTags(), initial.excludedTags());
        var predicates = new Choices<>("Predicate", labels(views.namedPredicates(), NamedTagPredicate::id,
                NamedTagPredicate::label), initial.includedPredicates(), initial.excludedPredicates());
        var sources = new Choices<>("Source", labels(sourceIds, Function.identity(), Function.identity()),
                initial.sourceIds(), null);
        var groupLabels = new LinkedHashMap<GroupIdentity, String>();
        groups.forEach((group, name) -> groupLabels.put(group, name + " (" + group.sourceId() + ")"));
        var groupScopes = new Choices<>("Group", groupLabels, initial.groups(), null);
        var facets = new FacetEditor(initial.facets());

        var tabs = new JTabbedPane();
        tabs.setName("inventoryFilterTabs");
        tabs.addTab("Tags", tags.panel("Require all included tags and reject any excluded tag."));
        tabs.addTab("Predicates", predicates.panel("Require all included predicates and reject any excluded predicate."));
        var scope = new JPanel(new MigLayout("insets 10, fill", "[grow,fill][grow,fill]", "[grow,fill]"));
        scope.add(sources.panel("Match any selected source."));
        scope.add(groupScopes.panel("Match any selected group."));
        tabs.addTab("Scope", scope);
        tabs.addTab("Facets", facets.panel);

        var message = new JLabel(" ");
        message.putClientProperty("html.disable", true);
        var content = new JPanel(new MigLayout("insets 0, fill", "[grow,fill]", "[grow,fill][]"));
        content.add(tabs, "wrap");
        content.add(message, "growx");

        var apply = new JButton("Apply Filters");
        var cancel = new JButton("Cancel");
        var pane = new JOptionPane(HelpSurfaces.withHelp(content, "connection.find"), JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION,
                null, new Object[]{apply, cancel}, apply);
        var dialog = ResizableOptionPane.createDialog(pane, owner, "Connection Filters");
        var accepted = new AtomicReference<InventoryQuery>();
        apply.addActionListener(event -> {
            var query = new InventoryQuery(tags.included(), tags.excluded(), sources.included(), initial.text(),
                    initial.profiles(), predicates.included(), predicates.excluded(), facets.conditions(), groupScopes.included());
            if (!views.index(tags.available()).unresolvedReferences(query).isEmpty()) {
                message.setText("Clear unavailable tags or predicates before applying.");
                return;
            }
            accepted.set(query);
            dialog.dispose();
        });
        cancel.addActionListener(event -> dialog.dispose());
        dialog.getRootPane().setDefaultButton(apply);
        dialog.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
                .put(KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), "cancelInventoryFilters");
        dialog.getRootPane().getActionMap().put("cancelInventoryFilters", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                dialog.dispose();
            }
        });
        try {
            dialog.setVisible(true);
        } finally {
            dialog.dispose();
        }
        return accepted.get();
    }

    public static SavedInventoryView choose(Component owner, List<SavedInventoryView> views, String title) {
        if (views.isEmpty()) {
            return null;
        }
        var choices = views.stream().map(ViewChoice::new).toArray(ViewChoice[]::new);
        var selected = (ViewChoice) ResizableOptionPane.showInputDialog(owner, "Saved view", title,
                JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]);
        return selected == null ? null : selected.view();
    }

    static NamedTagPredicate editPredicate(Component owner, String id, NamedTagPredicate initial,
                                           OrganizationSettings organization, ViewOrganization views) {
        var tags = new Choices<>("Tag", labels(organization.tags(), TagDefinition::id, TagDefinition::label),
                initial == null ? Set.of() : initial.includedTags(), initial == null ? Set.of() : initial.excludedTags());
        var predicates = views.namedPredicates().stream().filter(predicate -> !predicate.id().equals(id)).toList();
        var predicateChoices = new Choices<>("Predicate", labels(predicates, NamedTagPredicate::id, NamedTagPredicate::label),
                initial == null ? Set.of() : initial.includedPredicates(),
                initial == null ? Set.of() : initial.excludedPredicates());
        var tabs = new JTabbedPane();
        tabs.addTab("Tags", tags.panel("Require all included tags and reject any excluded tag."));
        tabs.addTab("Predicates", predicateChoices.panel("Require all included predicates and reject any excluded predicate."));
        var name = new JTextField(initial == null ? "" : initial.label(), 26);
        name.setName("inventoryPredicateName");
        var nameLabel = new JLabel("Name");
        nameLabel.setLabelFor(name);
        var form = new JPanel(new MigLayout("insets 0, fill", "[][grow,fill]", "[][grow,fill]"));
        form.add(nameLabel);
        form.add(name, "wrap");
        form.add(tabs, "span, grow");
        if (ResizableOptionPane.showConfirmDialog(owner, form, initial == null ? "New Predicate" : "Edit Predicate",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return null;
        }
        return new NamedTagPredicate(id, name.getText(), tags.included(), tags.excluded(),
                predicateChoices.included(), predicateChoices.excluded());
    }

    private record ViewChoice(SavedInventoryView view) {
        @Override public String toString() { return view.label(); }
    }

    private static <T, K> Map<K, String> labels(Collection<T> values, Function<T, K> key, Function<T, String> label) {
        return values.stream().collect(Collectors.toMap(key, label));
    }

    @SuppressWarnings("serial")
    private static final class Choices<K> extends AbstractTableModel {
        private final String title;
        private final Map<K, String> labels;
        private final List<K> rows;
        private final Set<K> included;
        private final Set<K> excluded;

        Choices(String title, Map<K, String> labels, Set<K> included, Set<K> excluded) {
            this.title = title;
            this.labels = Map.copyOf(labels);
            this.included = new LinkedHashSet<>(included);
            this.excluded = excluded == null ? null : new LinkedHashSet<>(excluded);
            var keys = new LinkedHashSet<>(labels.keySet());
            keys.addAll(included);
            if (excluded != null) {
                keys.addAll(excluded);
            }
            this.rows = keys.stream().sorted(Comparator.comparing(this::label, String.CASE_INSENSITIVE_ORDER)
                    .thenComparing(Object::toString)).toList();
        }

        Set<K> available() { return labels.keySet(); }
        Set<K> included() { return Set.copyOf(included); }
        Set<K> excluded() { return Set.copyOf(excluded); }

        private String label(K key) {
            return labels.getOrDefault(key, key + " (unavailable)");
        }

        @Override public int getRowCount() { return rows.size(); }
        @Override public int getColumnCount() { return excluded == null ? 2 : 3; }
        @Override public Class<?> getColumnClass(int column) { return column == 0 ? String.class : Boolean.class; }
        @Override public boolean isCellEditable(int row, int column) { return column != 0; }

        @Override
        public String getColumnName(int column) {
            return switch (column) {
                case 0 -> title;
                case 1 -> excluded == null ? "Match" : "Include";
                default -> "Exclude";
            };
        }

        @Override
        public Object getValueAt(int row, int column) {
            var key = rows.get(row);
            return switch (column) {
                case 0 -> label(key);
                case 1 -> included.contains(key);
                default -> excluded.contains(key);
            };
        }

        @Override
        public void setValueAt(Object checked, int row, int column) {
            var key = rows.get(row);
            var selected = column == 1 ? included : excluded;
            if (Boolean.TRUE.equals(checked)) {
                selected.add(key);
                if (excluded != null) {
                    (column == 1 ? excluded : included).remove(key);
                }
            } else {
                selected.remove(key);
            }
            fireTableRowsUpdated(row, row);
        }

        JPanel panel(String instructions) {
            var table = new JTable(this);
            table.setName("inventoryFilter" + title);
            table.getAccessibleContext().setAccessibleName(title + " filter");
            table.setCellSelectionEnabled(true);
            table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            table.putClientProperty("terminateEditOnFocusLost", true);
            var renderer = new DefaultTableCellRenderer();
            renderer.putClientProperty("html.disable", true);
            table.getColumnModel().getColumn(0).setCellRenderer(renderer);
            table.setPreferredScrollableViewportSize(new Dimension(250, 160));
            IntStream.range(1, getColumnCount()).forEach(index -> table.getColumnModel().getColumn(index).setMaxWidth(65));
            var clear = new JButton("Clear");
            clear.getAccessibleContext().setAccessibleName("Clear " + title.toLowerCase(Locale.ROOT) + " filter");
            clear.addActionListener(event -> {
                included.clear();
                if (excluded != null) {
                    excluded.clear();
                }
                fireTableDataChanged();
            });
            var panel = new JPanel(new MigLayout("insets 8, fill", "[grow,fill][]", "[][grow,fill]"));
            panel.add(new JLabel(instructions));
            panel.add(clear, "wrap");
            panel.add(new JScrollPane(table), "span, grow");
            return panel;
        }
    }

    private static final class FacetEditor {
        private final DefaultListModel<InventoryFacet.Condition> conditions = new DefaultListModel<>();
        private final JPanel panel = new JPanel(new MigLayout("insets 10, fill", "[][grow,fill][]", "[][][][grow,fill][]"));

        FacetEditor(List<InventoryFacet.Condition> initial) {
            conditions.addAll(initial);
            var facet = new JComboBox<>(InventoryFacet.values());
            facet.setName("inventoryFacetField");
            facet.setRenderer(new javax.swing.DefaultListCellRenderer() {
                @Override
                public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                                                               boolean selected, boolean focused) {
                    return super.getListCellRendererComponent(list, value instanceof InventoryFacet field
                            ? fieldLabel(field) : value, index, selected, focused);
                }
            });
            var state = new JComboBox<>(InventoryFacets.State.values());
            state.setName("inventoryFacetState");
            state.setSelectedItem(InventoryFacets.State.FRESH);
            var value = new JTextField(24);
            value.setName("inventoryFacetValue");
            value.setToolTipText("Enter a value or use env::prod, site::Prague, or role::database.");
            var add = new JButton("Add Condition");
            var remove = new JButton("Remove Selected");
            var status = new JLabel(" ");
            status.putClientProperty("html.disable", true);
            var list = new JList<>(conditions);
            list.setName("inventoryFacetConditions");
            list.getAccessibleContext().setAccessibleName("Facet conditions");
            var renderer = new javax.swing.DefaultListCellRenderer();
            renderer.putClientProperty("html.disable", true);
            list.setCellRenderer((component, condition, row, selected, focused) -> {
                var field = InventoryFacet.byId(condition.descriptorId()).orElseThrow();
                var label = fieldLabel(field) + " · " + condition.state().name().toLowerCase(Locale.ROOT);
                if (!condition.value().isEmpty()) {
                    label += " · " + condition.value();
                }
                return renderer.getListCellRendererComponent(component, label, row, selected, focused);
            });
            remove.setEnabled(false);
            list.addListSelectionListener(event -> remove.setEnabled(!list.isSelectionEmpty()));
            remove.addActionListener(event -> {
                var selected = list.getSelectedIndices();
                for (int index = selected.length - 1; index >= 0; index--) {
                    conditions.remove(selected[index]);
                }
                status.setText(" ");
            });
            state.addActionListener(event -> {
                var selected = (InventoryFacets.State) state.getSelectedItem();
                value.setEnabled(selected == InventoryFacets.State.FRESH || selected == InventoryFacets.State.STALE);
                status.setText(" ");
            });
            add.addActionListener(event -> {
                try {
                    var selectedState = (InventoryFacets.State) state.getSelectedItem();
                    var clause = condition((InventoryFacet) facet.getSelectedItem(), selectedState,
                            value.isEnabled() ? value.getText() : "");
                    var descriptor = InventoryFacet.byId(clause.descriptorId()).orElseThrow();
                    if (!descriptor.multiple()) {
                        for (var existing : conditions()) {
                            if (existing.descriptorId().equals(descriptor.id()) && !existing.equals(clause)) {
                                throw new IllegalArgumentException("Remove the existing condition for this field first.");
                            }
                        }
                    }
                    if (!conditions.contains(clause)) {
                        conditions.addElement(clause);
                    }
                    facet.setSelectedItem(descriptor);
                    list.setSelectedValue(clause, true);
                    value.setText("");
                    status.setText(" ");
                } catch (IllegalArgumentException exception) {
                    status.setText(exception.getMessage());
                }
            });
            panel.add(label("Field", facet));
            panel.add(facet, "wrap");
            panel.add(label("State", state));
            panel.add(state, "wrap");
            panel.add(label("Value (optional)", value));
            panel.add(value);
            panel.add(add, "wrap");
            panel.add(new JScrollPane(list), "span, grow, wrap");
            panel.add(status, "span 2, growx");
            panel.add(remove);
        }

        List<InventoryFacet.Condition> conditions() {
            return java.util.Collections.list(conditions.elements());
        }

        private static InventoryFacet.Condition condition(InventoryFacet field, InventoryFacets.State state, String value) {
            if (value.contains("::")) {
                var shorthand = InventoryFacet.parseShorthand(value);
                return new InventoryFacet.Condition(shorthand.descriptorId(), state, shorthand.value());
            }
            return new InventoryFacet.Condition(field.id(), state, value);
        }

        private static String fieldLabel(InventoryFacet field) {
            return switch (field) {
                case ENVIRONMENT -> "Environment";
                case SITE -> "Site";
                case ROLE -> "Role";
            };
        }

        private static JLabel label(String text, JComponent field) {
            var label = new JLabel(text);
            label.setLabelFor(field);
            return label;
        }
    }
}
